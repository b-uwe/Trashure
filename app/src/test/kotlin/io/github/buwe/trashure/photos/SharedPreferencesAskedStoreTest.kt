package io.github.buwe.trashure.photos

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Promise: what the app learned about refusals survives process death (a new store, same file). */
@RunWith(AndroidJUnit4::class)
class SharedPreferencesAskedStoreTest {
    private fun newStore() =
        SharedPreferencesAskedStore(
            ApplicationProvider
                .getApplicationContext<Application>()
                .getSharedPreferences(FILE, Context.MODE_PRIVATE),
        )

    @Test
    fun freshInstallKnowsNothing() {
        val store = newStore()

        assertEquals(false to false, store.asked to store.sawRationale)
    }

    @Test
    fun answersSurviveANewInstance() {
        newStore().apply {
            asked = true
            sawRationale = true
        }

        val reborn = newStore()
        assertEquals(true to true, reborn.asked to reborn.sawRationale)
    }

    private companion object {
        const val FILE = "asked_store_test"
    }
}
