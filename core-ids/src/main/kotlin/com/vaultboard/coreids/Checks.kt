// core-ids/src/main/kotlin/com/vaultboard/coreids/Checks.kt

package com.vaultboard.coreids

/** Análisis de texto del sistema, sin Android, para poder probarlo con ejemplos. */
internal object RootChecks {

    val SU_PATHS = listOf(
        "/system/bin", "/system/xbin", "/system/sbin", "/sbin", "/vendor/bin", "/product/bin",
        "/su/bin", "/data/local", "/data/local/bin", "/data/local/xbin", "/debug_ramdisk"
    ).map { "$it/su" }

    /** Cada paquete debe estar también en <queries>, o Android responderá que no existe. */
    val PACKAGES = listOf(
        "com.topjohnwu.magisk", "io.github.vvb2060.magisk", "io.github.huskydg.magisk",
        "me.weishu.kernelsu", "com.rifsxd.ksunext", "me.bmax.apatch",
        "eu.chainfire.supersu", "com.koushikdutta.superuser", "org.lsposed.manager"
    )

    private val SOURCES = setOf("magisk", "ksu", "apatch")

    /** /proc/self/mounts: "origen destino tipo opciones …". */
    fun hasRootMount(mounts: List<String>): Boolean = mounts.any { line ->
        val fields = line.split(' ')
        fields[0].lowercase() in SOURCES || fields.take(2).any { it.startsWith("/data/adb/") || "/.magisk" in it }
    }
}

internal object ProcessChecks {

    private val LIBRARIES = listOf("frida", "xposed", "liblspd", "libsubstrate", "zygisk")
    private val THREADS = listOf("gum-js-loop", "frida")

    /**
     * /proc/self/maps. Solo se mira el nombre del archivo: la ruta de instalación de la app lleva
     * texto aleatorio que podría coincidir por casualidad.
     */
    fun hasInjectedLibrary(maps: List<String>): Boolean = maps.any { line ->
        val file = line.substringAfter('/', "").substringAfterLast('/').lowercase()
        LIBRARIES.any { it in file }
    }

    fun hasInjectedThread(names: List<String>): Boolean = names.any { name -> THREADS.any { it in name.lowercase() } }

    /** /proc/self/status: TracerPid distinto de 0 si otro proceso controla este. */
    fun isTraced(status: List<String>): Boolean =
        status.firstOrNull { it.startsWith("TracerPid:") }
            ?.substringAfter(':')?.trim()?.toIntOrNull()?.let { it != 0 } ?: false
}
