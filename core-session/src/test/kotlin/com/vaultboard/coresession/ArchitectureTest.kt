package com.vaultboard.coresession

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reglas de bloqueo que el compilador no puede exigir (definitions.md §5.8). Si falla, no ampliar la
 * lista sin acordarlo antes: cada excepción deja vaultBoard abierta mientras se usa otra app.
 */
class ArchitectureTest {

    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").exists() }

    /** Código de la app por nombre de archivo, sin comentarios ni imports. */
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
            setOf("SecureActivity.kt", "CameraPermissionGate.kt"), // el permiso solo pausa la pantalla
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

    /** Lo descifrado se podría copiar, y otra app leería el portapapeles (§10). */
    @Test
    fun shownTextCannotBeSelected() {
        assertEquals(emptySet<String>(), filesWith("""\bSelectionContainer\b|textIsSelectable|setTextIsSelectable"""))
    }

    /** Con dos copias de una pantalla protegida habría dos logins, uno encima del otro. */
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
