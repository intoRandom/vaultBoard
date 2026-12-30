package com.vaultboard.coresession

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Locking rules the compiler cannot enforce (definitions.md §5.8). If it fails, do not extend the
 * list without agreeing on it first: each exception leaves vaultBoard open while another app is used.
 */
class ArchitectureTest {

    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").exists() }

    /** App code by file name, without comments or imports. */
    private val sources: Map<String, String> = root.listFiles().orEmpty()
        .map { File(it, "src/main") }.filter { it.isDirectory }
        .flatMap { it.walkTopDown().filter { file -> file.extension == "kt" || file.extension == "java" } }
        .associate { it.name to it.readText().withoutComments() }

    private fun String.withoutComments() = replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lineSequence().map { it.substringBefore("//") }.filterNot { it.startsWith("import ") }.joinToString("\n")

    private fun filesWith(pattern: String) = sources.filterValues { Regex(pattern).containsMatchIn(it) }.keys

    @Test
    fun sourcesAreFound() {
        assertTrue(sources.keys.containsAll(listOf("MainActivity.kt", "CryptoPanelActivity.kt", "LockException.kt")))
    }

    @Test
    fun onlyThePickerWaitsForAnotherApp() {
        assertEquals(
            setOf("SecureActivity.kt", "CameraPermissionGate.kt"), // the permission only pauses the screen
            filesWith("""rememberLauncherForActivityResult|registerForActivityResult|startActivityForResult|ACTION_GET_CONTENT|ACTION_PICK""")
        )
        assertTrue("RequestPermission()" in sources.getValue("CameraPermissionGate.kt"))
        assertEquals(setOf("SecureActivity.kt", "FilePicker.kt"), filesWith("""\bopenPicker\("""))
    }

    @Test
    fun onlyThePickerAndBiometricsStartALockException() {
        assertEquals(setOf("FilePicker.kt", "BiometricGateChannel.kt"), filesWith("""LockException\s*\.\s*begin"""))
        assertTrue(filesWith("""\bLockException\b""").all {
            it in setOf(
                "LockException.kt", "SecureScreen.kt", "SessionComponents.kt",
                "FilePicker.kt", "BiometricGateChannel.kt", "BiometricGateActivity.kt"
            )
        })
    }

    @Test
    fun everyActivityIsSecure_orShowsNoPrivateData() {
        val otherBase = filesWith("""class \w+\s*(\([^)]*\))?\s*:\s*(?!SecureActivity\()[\w.]*Activity\(""")
        assertEquals(setOf("SecureActivity.kt", "BiometricGateActivity.kt", "ReceiveFileActivity.kt"), otherBase)
        assertEquals(setOf("SecureActivity.kt", "SecureScreen.kt"), filesWith("""\binstallSecureScreen\("""))
    }

    /** Decrypted content could be copied, and another app would read the clipboard (§10). */
    @Test
    fun shownTextCannotBeSelected() {
        assertEquals(emptySet<String>(), filesWith("""\bSelectionContainer\b|textIsSelectable|setTextIsSelectable"""))
    }

    /** With two copies of a protected screen there would be two logins, one on top of the other. */
    @Test
    fun everySecureActivity_hasASingleCopy() {
        val manifests = root.listFiles().orEmpty().map { File(it, "src/main/AndroidManifest.xml") }.filter { it.exists() }
        val activities = manifests.flatMap { Regex("""<activity\b[^>]*>""").findAll(it.readText()).map { tag -> tag.value } }
        val secure = filesWith("""class \w+[^{]*:\s*SecureActivity\(""").map { it.removeSuffix(".kt") }
        assertEquals(setOf("MainActivity", "CryptoPanelActivity"), secure.toSet())
        for (name in secure) {
            val declared = activities.single { ".$name\"" in it }
            assertTrue(name, "android:launchMode=\"singleTask\"" in declared)
        }
    }
}
