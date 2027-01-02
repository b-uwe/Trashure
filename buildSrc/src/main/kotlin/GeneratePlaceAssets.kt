import groovy.json.JsonSlurper
import io.github.buwe.trashure.places.LonLat
import io.github.buwe.trashure.places.PlaceAssets
import io.github.buwe.trashure.places.SourceCity
import io.github.buwe.trashure.places.SourceProvince
import io.github.buwe.trashure.places.SourceSea
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Writes the place lists of the app from the dumps in [sources]. Run by hand only (`./gradlew generatePlaceAssets`):
 * it is no part of any build, never touches the network, and refuses dumps other than the ones pinned in [SOURCES].
 */
abstract class GeneratePlaceAssets : DefaultTask() {
    @get:InputDirectory
    abstract val sources: DirectoryProperty

    @get:OutputDirectory
    abstract val assets: DirectoryProperty

    @TaskAction
    fun generate() {
        val dir = sources.get().asFile
        SOURCES.forEach { source -> source.verify(File(dir, source.file)) }
        val provinces = readProvinces(File(dir, PROVINCES_FILE))
        val cities = readCities(File(dir, CITIES_FILE))
        val provinceOf = PlaceAssets.assignCities(cities, provinces)
        val seas = PlaceAssets.joinSeas(readSeas(File(dir, SEAS_FILE)))
        val out = assets.get().asFile
        File(out, "provinces.bin").writeBytes(PlaceAssets.encodeProvinces(provinces))
        File(out, "cities.bin").writeBytes(PlaceAssets.encodeCities(cities, provinceOf))
        File(out, "seas.bin").writeBytes(PlaceAssets.encodeSeas(seas))
        File(out, "README.md").writeText(readme())
        logger.lifecycle("${provinces.size} provinces, ${provinceOf.size} of ${cities.size} cities placed")
        logger.lifecycle("${seas.size} seas")
        CHECKED_CITIES.forEach { id ->
            val city = cities.first { it.id == id }
            logger.lifecycle("${city.name} (${city.countryIso2}) → ${provinceOf[id]}")
        }
    }

    private fun readProvinces(file: File): List<SourceProvince> {
        val features = (JsonSlurper().parse(file) as Map<*, *>)["features"] as List<*>
        return features.mapNotNull { feature ->
            val properties = (feature as Map<*, *>)["properties"] as Map<*, *>
            val code = properties["adm1_code"] as String
            val country = COUNTRY_OF[code] ?: properties["iso_a2"] as String
            when {
                code in DROPPED -> {
                    null
                }

                !country.matches(ISO2) -> {
                    throw GradleException("Province $code has no country: $country")
                }

                else -> {
                    SourceProvince(
                        code = code,
                        gnA1Code = properties["gn_a1_code"] as String? ?: "",
                        name =
                            NAME_KEYS.firstNotNullOfOrNull { key -> (properties[key] as String?)?.ifBlank { null } }
                                ?: "",
                        countryIso2 = country,
                        rings = polygons(feature["geometry"] as Map<*, *>).flatten().map(::simplified),
                    )
                }
            }
        }
    }

    private fun readSeas(file: File): List<SourceSea> {
        val features = (JsonSlurper().parse(file) as Map<*, *>)["features"] as List<*>
        return features.map { feature ->
            val properties = (feature as Map<*, *>)["properties"] as Map<*, *>
            SourceSea(
                id = (properties["ne_id"] as Number).toLong(),
                name = properties["name_de"] as String? ?: "",
                rings = polygons(feature["geometry"] as Map<*, *>).flatten().map(::simplified),
            )
        }
    }

    /** A ring too small to keep its shape keeps all its points instead: it stays an island, never vanishes. */
    private fun simplified(ring: List<LonLat>): List<LonLat> =
        PlaceAssets.simplify(ring, TOLERANCE_DEGREES).takeIf { it.size >= MIN_RING_POINTS } ?: ring

    private fun polygons(geometry: Map<*, *>): List<List<List<LonLat>>> {
        val coordinates = geometry["coordinates"] as List<*>
        val polygons = if (geometry["type"] == "Polygon") listOf(coordinates) else coordinates
        return polygons.map { polygon ->
            (polygon as List<*>).map { ring ->
                (ring as List<*>).map { point ->
                    val (lon, lat) = point as List<*>
                    LonLat((lon as Number).toDouble(), (lat as Number).toDouble())
                }
            }
        }
    }

    private fun readCities(file: File): List<SourceCity> =
        ZipFile(file).use { zip ->
            zip.getInputStream(zip.getEntry(CITIES_ENTRY)).bufferedReader().readLines().mapNotNull { line ->
                val column = line.split('\t')
                if (column[CITY_FEATURE] == DISTRICT) return@mapNotNull null
                SourceCity(
                    id = column[CITY_ID].toLong(),
                    name = column[CITY_NAME],
                    countryIso2 = column[CITY_COUNTRY].let { CITY_COUNTRY_OF[it] ?: it },
                    admin1Code = column[CITY_ADMIN1],
                    position = LonLat(column[CITY_LON].toDouble(), column[CITY_LAT].toDouble()),
                )
            }
        }

    private fun readme(): String =
        buildString {
            appendLine("# Place lists")
            appendLine()
            appendLine("Generated by `./gradlew generatePlaceAssets` from the dumps below; do not edit by hand.")
            appendLine("Format ${PlaceAssets.FORMAT}, borders simplified to $TOLERANCE_DEGREES°.")
            appendLine()
            SOURCES.forEach { appendLine("- ${it.file}: ${it.url} (${it.version}), SHA-256 ${it.sha256}") }
            appendLine()
            appendLine("Natural Earth: public domain. GeoNames: CC BY 4.0, shortened.")
        }

    /** A pinned dump. */
    private data class Source(
        val file: String,
        val url: String,
        val version: String,
        val sha256: String,
    ) {
        fun verify(file: File) {
            if (!file.isFile) throw GradleException("Missing $file: download it from $url")
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(BUFFER_BYTES)
                generateSequence { input.read(buffer).takeIf { it > 0 } }.forEach { digest.update(buffer, 0, it) }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (actual != sha256) throw GradleException("$file is not the pinned dump ($version): SHA-256 $actual")
        }
    }

    private companion object {
        const val PROVINCES_FILE = "ne_10m_admin_1_states_provinces.geojson"
        const val CITIES_FILE = "cities5000.zip"
        const val SEAS_FILE = "ne_10m_geography_marine_polys.geojson"
        const val CITIES_ENTRY = "cities5000.txt"
        const val TOLERANCE_DEGREES = 0.01
        const val MIN_RING_POINTS = 4
        const val BUFFER_BYTES = 1 shl 16
        const val CITY_ID = 0
        const val CITY_NAME = 1
        const val CITY_LAT = 4
        const val CITY_LON = 5
        const val CITY_FEATURE = 7
        const val CITY_COUNTRY = 8

        /** GeoNames' feature code for a district of a city: its photos belong to the whole city (UX decision). */
        const val DISTRICT = "PPLX"
        const val CITY_ADMIN1 = 10

        /** German name first; empty for a few small unnamed parts, which the app shows by their country. */
        val NAME_KEYS = listOf("name_de", "name")

        /**
         * Cities UX named as proof, by GeoNames id: Mombasa, Santander, Bournemouth (fallbacks), Saint-Denis
         * (Réunion), Pointe-à-Pitre, Longyearbyen (overseas territories).
         */
        val CHECKED_CITIES = listOf(186_301L, 3_109_718L, 2_655_095L, 935_264L, 3_578_599L, 2_729_907L)

        /** Overseas territories with their own GeoNames country, which Natural Earth counts as provinces. */
        val CITY_COUNTRY_OF =
            mapOf("GF" to "FR", "GP" to "FR", "MQ" to "FR", "RE" to "FR", "YT" to "FR", "BQ" to "NL", "SJ" to "NO")

        val ISO2 = Regex("[A-Z]{2}")

        /**
         * Provinces without an ISO country in Natural Earth, placed where a traveller looks for their photos
         * (UX decision, no political statement).
         */
        val COUNTRY_OF =
            mapOf(
                "CYN+00?" to "CY",
                "WSB-5133" to "CY",
                "ESB-5132" to "CY",
                "SOL+00?" to "SO",
                "USG+00?" to "CU",
                "KAB+00?" to "KZ",
                "IOA-1928" to "CC",
                "IOA-2652" to "CX",
                "CSI+00?" to "AU",
                "CLP+00?" to "FR",
            )

        /** Disputed areas that belong to no country here: photos there count as outside every province. */
        val DROPPED = setOf("KAS+00?", "PGA+00?")

        val SOURCES =
            listOf(
                Source(
                    PROVINCES_FILE,
                    "https://raw.githubusercontent.com/nvkelso/natural-earth-vector/v5.1.2/geojson/$PROVINCES_FILE",
                    "Natural Earth v5.1.2",
                    "22d0e3ad85eb3e27f17cabf8ba2d50e554fbc27a87796ff891d958185da62fb5",
                ),
                Source(
                    CITIES_FILE,
                    "https://download.geonames.org/export/dump/$CITIES_FILE",
                    "GeoNames dump 2026-12-31",
                    "cb97c3e5b88f711340e5a64f1f0092df8adbb63ce076ed89e7e5717adbea4a33",
                ),
                Source(
                    SEAS_FILE,
                    "https://raw.githubusercontent.com/nvkelso/natural-earth-vector/v5.1.2/geojson/$SEAS_FILE",
                    "Natural Earth v5.1.2",
                    "53f865e8ffa966cdd402145c82c5cd14ee7ce974cd0eb9a3f59f03a4cfd2d66c",
                ),
            )
    }
}
