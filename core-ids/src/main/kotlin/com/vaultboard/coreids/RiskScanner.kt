// core-ids/src/main/kotlin/com/vaultboard/coreids/RiskScanner.kt

package com.vaultboard.coreids

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import android.util.Log
import android.view.accessibility.AccessibilityManager
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_LABEL_CHARS = 60

/**
 * Local checks (definitions.md §11). They raise the cost of an attack; they don't guarantee detection.
 * Frida's ports are not probed: that would require the INTERNET permission.
 */
internal class RiskScanner(
    private val context: Context,
    private val debugBuild: Boolean,
    private val officialSignature: String?,
    private val simulatedRisks: () -> Set<Risk>
) {
    private val packageManager = context.packageManager

    suspend fun scan(): Set<Risk> = withContext(Dispatchers.IO) {
        buildSet {
            addAll(check { if (isRooted()) setOf(Risk(RiskType.ROOT)) else emptySet() })
            addAll(check { if (isTampered()) setOf(Risk(RiskType.TAMPERING)) else emptySet() })
            addAll(check { if (isDebugged()) setOf(Risk(RiskType.DEBUGGER)) else emptySet() })
            addAll(check { if (isResigned()) setOf(Risk(RiskType.SIGNATURE)) else emptySet() })
            addAll(check { if (isEmulator(Build.HARDWARE, Build.PRODUCT)) setOf(Risk(RiskType.EMULATOR)) else emptySet() })
            addAll(check(::accessibilityServices))
            addAll(simulatedRisks())
        }
    }

    /** A check that fails is not a detection and does not stop the others. */
    private inline fun check(block: () -> Set<Risk>): Set<Risk> = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("vaultBoard", "Scan: ${e.javaClass.name}")
        emptySet()
    }

    private fun isRooted(): Boolean =
        RootChecks.SU_PATHS.any { File(it).exists() } ||
            RootChecks.PACKAGES.any(::isInstalled) ||
            RootChecks.hasRootMount(File("/proc/self/mounts").readLines())

    private fun isInstalled(name: String): Boolean = try {
        packageManager.getPackageInfo(name, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private fun isTampered(): Boolean =
        ProcessChecks.hasInjectedLibrary(File("/proc/self/maps").readLines()) ||
            ProcessChecks.hasInjectedThread(threadNames()) ||
            hasXposed()

    private fun threadNames(): List<String> =
        File("/proc/self/task").listFiles().orEmpty().mapNotNull {
            // A thread may end between the listing and the read.
            runCatching { File(it, "comm").readText().trim() }.getOrNull()
        }

    private fun hasXposed(): Boolean = try {
        Class.forName("de.robv.android.xposed.XposedBridge", false, ClassLoader.getSystemClassLoader())
        true
    } catch (_: ClassNotFoundException) {
        false
    }

    private fun isDebugged(): Boolean =
        Debug.isDebuggerConnected() ||
            ProcessChecks.isTraced(File("/proc/self/status").readLines()) ||
            (!debugBuild && context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)

    private fun isResigned(): Boolean {
        val expected = officialSignature ?: return false
        return !isOfficial(expected, signersOf(context.packageName))
    }

    /** SHA-256 (hex) of the certificates an app is signed with. */
    private fun signersOf(packageName: String): List<String> = packageManager
        .getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        .signingInfo?.apkContentsSigners.orEmpty().map { sha256(it.toByteArray()) }

    /** If the signature cannot be read, the service is still reported. */
    private fun signersOrNone(packageName: String): List<String> = try {
        signersOf(packageName)
    } catch (_: PackageManager.NameNotFoundException) {
        emptyList()
    }

    /** Third-party ones only: preinstalled ones (TalkBack) are part of the system. */
    private fun accessibilityServices(): Set<Risk> =
        context.getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .mapNotNull { it.resolveInfo }
            .filter { it.serviceInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM == 0 }
            .mapTo(LinkedHashSet()) {
                val name = ComponentName(it.serviceInfo.packageName, it.serviceInfo.name).flattenToString()
                val identity = serviceIdentity(name, signersOrNone(it.serviceInfo.packageName))
                Risk(RiskType.ACCESSIBILITY, identity, visibleLabel(it.loadLabel(packageManager), it.serviceInfo.packageName))
            }
}

/**
 * The package and class names are chosen by whoever makes the app: without the signature, another app with
 * the same names would inherit the original's muted alert.
 */
internal fun serviceIdentity(component: String, signers: List<String>): String =
    "$component ${signers.sorted().joinToString("+")}"

/** They isolate the name: its writing direction does not affect what comes after it. */
private const val ISOLATE_START = '\u2068'
private const val ISOLATE_END = '\u2069'

/**
 * The name is chosen by the other app: on one line, bounded, without invisible characters, which could
 * reorder the text, and always next to its package.
 */
internal fun visibleLabel(label: CharSequence, packageName: String): String {
    val name = label.filterNot { Character.getType(it) == Character.FORMAT.toInt() }
        .map { if (it.isISOControl() || it.isWhitespace()) ' ' else it }
        .joinToString("").trim().take(MAX_LABEL_CHARS)
    return if (name.isEmpty()) packageName else "$ISOLATE_START$name$ISOLATE_END ($packageName)"
}

private fun sha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

internal fun isOfficial(expected: String, signers: List<String>): Boolean =
    signers.isNotEmpty() && signers.all { it.equals(expected, ignoreCase = true) }

internal fun isEmulator(hardware: String, product: String): Boolean =
    hardware in setOf("goldfish", "ranchu", "cutf_cvm", "vbox86") ||
        product.startsWith("sdk_") || product == "sdk" || product.startsWith("vbox86")
