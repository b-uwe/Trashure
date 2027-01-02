package io.github.buwe.trashure.places

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Promises of PR 14, item 1 (page rev 1798635138-1c20), 3 and 4: "N von M Fotos gelesen" counts only the photos not
 * read yet; each photo is read once, after a restart only the new ones, after process death only those not saved
 * yet; a full storage does not stop the reading; place lists that cannot be read end in "Erneut versuchen".
 * Reading never runs on the caller's thread.
 */
@RunWith(AndroidJUnit4::class)
class PlaceReaderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val thread = Executors.newSingleThreadExecutor { work -> Thread(work, READER_THREAD) }
    private val dispatcher = thread.asCoroutineDispatcher()

    @After
    fun stopThread() = dispatcher.close()

    private val file by lazy { File(folder.root, "places") }

    // Ids divisible by 3 were taken on land, the others at sea, id 1 without a position.
    private fun at(id: Int): LonLat? =
        when {
            id == 1 -> null
            id % 3 == 0 -> LonLat(0.5, 0.5)
            else -> LonLat(SEA, SEA)
        }

    private fun placeOf(id: Int): Place =
        when {
            id == 1 -> Place.NONE
            id % 3 == 0 -> Place("AA", "AA-1", null)
            else -> Place(sea = OCEAN)
        }

    /** Every photo asked for, on the thread it was asked on. */
    private val asked = Collections.synchronizedList(mutableListOf<Pair<Uri, String>>())

    private val located = PhotoLocations { uri -> at(uri.id()).also { asked += uri to thread() } }

    private val listsLoaded = AtomicInteger()

    private val lists = {
        check(thread() == READER_THREAD)
        listsLoaded.incrementAndGet()
        anyThreadLists()
    }

    /** The lists of [lists], loaded on whichever thread asks. */
    private fun anyThreadLists() =
        PlaceIndex.load(
            provinceList(TestProvince("AA-1", "AA", square(0.0, 0.0, 1.0, 1.0), name = NAME)),
            cityList(),
            seaList(TestSea(OCEAN, square(2.0, 2.0, 80.0, 80.0))),
        )

    /** A fresh reader on the same file, as after a restart. */
    private fun reader(
        locations: PhotoLocations = located,
        index: () -> PlaceIndex = lists,
    ) = PlaceReader(locations, PhotoPlaceStore(file), index, dispatcher)

    private fun read(
        reader: PlaceReader,
        uris: List<Uri>,
    ) = runBlocking { reader.read(uris).toList() }

    private fun places(ids: IntRange) = ids.associate { uri(it) to placeOf(it) }

    @Test
    fun eachPhotoIsReadOnceAfterARestartOnlyTheNewOnes() {
        val first = read(reader(), uris(0 until MANY))

        assertEquals(PlaceProgress.Read(places(0 until MANY)), first.last())
        assertEquals(uris(0 until MANY), asked.map { it.first })

        asked.clear()
        val later = reader()
        val second = read(later, uris(0 until MANY + NEW))

        assertEquals(uris(MANY until MANY + NEW), asked.map { it.first })
        assertEquals(PlaceProgress.Read(places(0 until MANY + NEW)), second.last())
        assertEquals(places(0 until MANY + NEW), runBlocking { later.known() })
        // "N von M" counts only the new photos, up to all of them.
        val counted = second.filterIsInstance<PlaceProgress.Reading>()
        assertTrue(counted.all { it.total == NEW })
        assertEquals(NEW, counted.last().done)

        // Every place known: no "N von M", no photo opened, only the places.
        asked.clear()
        assertEquals(listOf(PlaceProgress.Read(places(0 until MANY + NEW))), read(later, uris(0 until MANY + NEW)))
        assertTrue(asked.isEmpty())
    }

    // Over many photos the count goes up photo by photo and ends at all of them, never past.
    @Test
    fun theCountClimbsToAllPhotosNotReadYet() {
        val counted = read(reader(), uris(0 until MANY)).filterIsInstance<PlaceProgress.Reading>()

        // Device test of 0.0.18: "N von M" moves with every photo read, not once per batch.
        assertTrue(counted.all { it.total == MANY })
        assertEquals((0..MANY).toList(), counted.map { it.done })
    }

    // Process death mid-way: what was saved is not read again, at most the last unsaved batch is.
    @Test
    fun afterProcessDeathOnlyThePhotosNotSavedYetAreReadAgain() {
        val stuck = CompletableDeferred<Unit>()
        val dying =
            PhotoLocations { uri ->
                if (uri.id() == DIES_AT) {
                    stuck.complete(Unit)
                    awaitCancellation()
                }
                at(uri.id())
            }
        runBlocking {
            val reading = launch { reader(dying).read(uris(0 until MANY)).collect {} }
            stuck.await()
            reading.cancelAndJoin()
        }

        read(reader(), uris(0 until MANY))

        assertEquals(uris(SAVED until MANY), asked.map { it.first })
    }

    // Storage full: the reading goes on, and the places read are known until the app ends.
    @Test
    fun aPlaceThatCannotBeSavedDoesNotStopTheReading() {
        try {
            check(folder.root.setWritable(false))
            val reader = reader()

            assertEquals(PlaceProgress.Read(places(0 until MANY)), read(reader, uris(0 until MANY)).last())
            assertEquals(places(0 until MANY), runBlocking { reader.known() })
        } finally {
            folder.root.setWritable(true)
        }
    }

    // PR 14, item 1-ii: without the location permission no photo is taken for "Ohne Ortsangabe": the batches read
    // before stay, the one under way is dropped, and the next reading with the permission reads all the rest.
    @Test
    fun withoutTheLocationPermissionNoPhotoIsSavedWithoutAPlace() {
        val refused = PhotoLocations { uri -> if (uri.id() >= REFUSED_FROM) throw LocationRefused() else at(uri.id()) }
        val reader = reader(refused)

        assertEquals(PlaceProgress.Refused, read(reader, uris(0 until MANY)).last())
        assertEquals(places(0 until PlaceReader.BATCH), runBlocking { reader.known() })

        read(reader(), uris(0 until MANY))
        assertEquals(uris(PlaceReader.BATCH until MANY), asked.map { it.first })
    }

    // The lists are big: they load for the names only once a screen shows a place they name, and only once.
    @Test
    fun theNamesLoadOnlyOnceNeeded() =
        runBlocking {
            val loader = PlaceNameLoader(reader(), this)
            settle()
            assertEquals(0, listsLoaded.get())
            assertEquals(null, loader.names.value.name(PROVINCE))

            loader.need()
            loader.need()
            settle()
            loader.need()
            settle()

            assertEquals(NAME, loader.names.value.name(PROVINCE))
            assertEquals(1, listsLoaded.get())
        }

    // Lists that cannot be read name nothing, the code stands in; the next need tries again and then names it. Also
    // when the reading does not wait at all and is over before need() returns.
    @Test
    fun namesThatCannotBeReadAreTriedAgainAtTheNextNeed() {
        for (broken in listOf(IOException("asset"), IllegalArgumentException("damaged"))) {
            for (immediate in listOf(false, true)) {
                var fails = true
                val index = { if (fails) throw broken else if (immediate) anyThreadLists() else lists() }
                val case = "$broken, immediate $immediate"
                runBlocking {
                    val loader =
                        if (immediate) {
                            val reader = PlaceReader(located, PhotoPlaceStore(file), index, Dispatchers.Unconfined)
                            PlaceNameLoader(reader, this + Dispatchers.Unconfined)
                        } else {
                            PlaceNameLoader(reader(index = index), this)
                        }
                    loader.need()
                    settle()
                    assertEquals(case, null, loader.names.value.name(PROVINCE))

                    fails = false
                    loader.need()
                    settle()
                    assertEquals(case, NAME, loader.names.value.name(PROVINCE))
                }
            }
        }
    }

    /** Waits for everything [PlaceNameLoader] started in this scope. */
    private suspend fun CoroutineScope.settle() = coroutineContext.job.children.toList().joinAll()

    @Test
    fun placeListsThatCannotBeReadEndInFailed() {
        for (broken in listOf(IOException("asset"), IllegalArgumentException("damaged"))) {
            val progress = read(reader(index = { throw broken }), uris(0 until MANY))

            assertEquals(broken.toString(), PlaceProgress.Failed, progress.last())
        }
    }

    // The lists are big: they are loaded once per reader, and nothing is read on the caller's thread.
    @Test
    fun theListsAreLoadedOnceAndEverythingRunsOffTheCallersThread() {
        val reader = reader()
        read(reader, uris(0 until NEW))
        read(reader, uris(0 until NEW + NEW))

        assertEquals(1, listsLoaded.get())
        assertEquals(setOf(READER_THREAD), asked.map { it.second }.toSet())
    }

    private companion object {
        const val NAME = "Aa-Land"
        val PROVINCE = PlaceKey.Province("AA-1")
        const val READER_THREAD = "place-reader"
        const val MANY = 2 * PlaceReader.BATCH + 50
        const val NEW = 10
        const val SAVED = PlaceReader.BATCH * 2
        const val DIES_AT = SAVED + 20
        const val SEA = 50.0
        const val OCEAN = 1L
        const val REFUSED_FROM = PlaceReader.BATCH + 20

        // Coroutine debug mode (on under -ea) adds " @coroutine#N" to the thread's name.
        fun thread() = Thread.currentThread().name.substringBefore(" @")

        fun uri(id: Int): Uri = Uri.parse("content://media/external/images/media/$id")

        fun uris(ids: IntRange) = ids.map(::uri)

        fun Uri.id() = lastPathSegment.orEmpty().toInt()
    }
}
