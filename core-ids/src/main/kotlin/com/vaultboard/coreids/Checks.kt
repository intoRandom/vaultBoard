// core-ids/src/main/kotlin/com/vaultboard/coreids/Checks.kt

package com.vaultboard.coreids

/** Parsing of system text, without Android, so it can be tested with samples. */
internal object RootChecks {

    val SU_PATHS = listOf(
        "/system/bin", "/system/xbin", "/system/sbin", "/sbin", "/vendor/bin", "/product/bin",
        "/su/bin", "/data/local", "/data/local/bin", "/data/local/xbin", "/debug_ramdisk"
    ).map { "$it/su" }

    /** Every package must also be in <queries>, or Android will answer that it does not exist. */
    val PACKAGES = listOf(
        "com.topjohnwu.magisk", "io.github.vvb2060.magisk", "io.github.huskydg.magisk",
        "me.weishu.kernelsu", "com.rifsxd.ksunext", "me.bmax.apatch",
        "eu.chainfire.supersu", "com.koushikdutta.superuser", "org.lsposed.manager"
    )

    private val SOURCES = setOf("magisk", "ksu", "apatch")

    /** /proc/self/mounts: "source target type options …". */
    fun hasRootMount(mounts: List<String>): Boolean = mounts.any { line ->
        val fields = line.split(' ')
        fields[0].lowercase() in SOURCES || fields.take(2).any { it.startsWith("/data/adb/") || "/.magisk" in it }
    }
}

internal object ProcessChecks {

    private val LIBRARIES = listOf("frida", "xposed", "liblspd", "libsubstrate", "zygisk")
    private val THREADS = listOf("gum-js-loop", "frida")

    /**
     * /proc/self/maps. Only the file name is checked: the app's install path contains random text
     * that could match by chance.
     */
    fun hasInjectedLibrary(maps: List<String>): Boolean = maps.any { line ->
        val file = line.substringAfter('/', "").substringAfterLast('/').lowercase()
        LIBRARIES.any { it in file }
    }

    fun hasInjectedThread(names: List<String>): Boolean = names.any { name -> THREADS.any { it in name.lowercase() } }

    /** /proc/self/status: TracerPid other than 0 if another process controls this one. */
    fun isTraced(status: List<String>): Boolean =
        status.firstOrNull { it.startsWith("TracerPid:") }
            ?.substringAfter(':')?.trim()?.toIntOrNull()?.let { it != 0 } ?: false
}
