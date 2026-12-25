package io.github.buwe.trashure.guard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Promise: every permission request shows the system dialog, the app never
 * opens the settings start page (DESIGN_PRINCIPLES.md, principle 4).
 */
class SettingsStartPageGuardTest {
    @Test
    fun appSourcesNeverReferenceSettingsStartPage() {
        // Every shipped source set (main, debug, release, flavors), never test code.
        val shippedSourceSets =
            File("src")
                .listFiles()
                .orEmpty()
                .filter { it.isDirectory && !it.name.startsWith("test") && !it.name.startsWith("androidTest") }

        val scannedFiles =
            shippedSourceSets
                .flatMap { it.walkTopDown().toList() }
                .filter { it.isFile && it.extension in SCANNED_EXTENSIONS }
        assertTrue(
            "Guard misses the main manifest: wrong scan root",
            scannedFiles.any { it.invariantSeparatorsPath == "src/main/AndroidManifest.xml" },
        )

        val violations =
            scannedFiles
                .flatMap { file ->
                    file.readLines().mapIndexedNotNull { index, line ->
                        "${file.path}:${index + 1}".takeIf { referencesSettingsStartPage(line) }
                    }
                }

        assertEquals("Settings start page referenced, use the system dialog", emptyList<String>(), violations)
    }

    @Test
    fun detectorCatchesConstantAndActionString() {
        assertTrue(referencesSettingsStartPage("startActivity(Intent(Settings.ACTION_SETTINGS))"))
        assertTrue(referencesSettingsStartPage("import android.provider.Settings.ACTION_SETTINGS"))
        assertTrue(referencesSettingsStartPage("<action android:name=\"android.settings.SETTINGS\" />"))
    }

    @Test
    fun detectorAllowsOtherSettingsActions() {
        assertFalse(referencesSettingsStartPage("Settings.ACTION_APPLICATION_DETAILS_SETTINGS"))
        assertFalse(referencesSettingsStartPage("\"android.settings.APPLICATION_DETAILS_SETTINGS\""))
    }

    private companion object {
        val SCANNED_EXTENSIONS = setOf("kt", "java", "xml")
        val FORBIDDEN = Regex("""\bACTION_SETTINGS\b|"android\.settings\.SETTINGS"""")

        fun referencesSettingsStartPage(line: String): Boolean = FORBIDDEN.containsMatchIn(line)
    }
}
