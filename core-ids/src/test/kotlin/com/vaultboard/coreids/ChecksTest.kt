package com.vaultboard.coreids

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChecksTest {

    @Test
    fun rootMounts() {
        assertFalse(
            RootChecks.hasRootMount(
                listOf("/dev/block/dm-5 / ext4 ro,seclabel 0 0", "tmpfs /dev tmpfs rw,mode=755 0 0", "")
            )
        )
        assertTrue(RootChecks.hasRootMount(listOf("magisk /system/bin tmpfs ro 0 0")))
        assertTrue(RootChecks.hasRootMount(listOf("KSU /system overlay ro 0 0")))
        assertTrue(RootChecks.hasRootMount(listOf("/data/adb/modules /system/etc ext4 ro 0 0")))
    }

    @Test
    fun injectedLibraries_matchOnlyTheFileName() {
        val base = "7f00-7f10 r-xp 00000000 fd:05 1234   "
        assertFalse(ProcessChecks.hasInjectedLibrary(listOf("7f00-7f10 rw-p 00000000 00:00 0", "$base/system/lib64/libc.so")))
        assertFalse(ProcessChecks.hasInjectedLibrary(listOf("$base/data/app/~~xFridAzz==/com.vaultboard.app-1/base.apk")))
        assertTrue(ProcessChecks.hasInjectedLibrary(listOf("$base/data/local/tmp/re.frida.server/frida-agent-64.so")))
        assertTrue(ProcessChecks.hasInjectedLibrary(listOf("$base/system/framework/XposedBridge.jar (deleted)")))
    }

    @Test
    fun injectedThreads() {
        assertFalse(ProcessChecks.hasInjectedThread(listOf("main", "RenderThread", "DefaultDispatch")))
        assertTrue(ProcessChecks.hasInjectedThread(listOf("main", "gum-js-loop")))
    }

    @Test
    fun tracer() {
        assertFalse(ProcessChecks.isTraced(listOf("Name:\tvaultboard", "TracerPid:\t0")))
        assertTrue(ProcessChecks.isTraced(listOf("TracerPid:\t4321")))
        assertFalse(ProcessChecks.isTraced(emptyList()))
    }

    @Test
    fun emulators() {
        assertTrue(isEmulator(hardware = "ranchu", product = "sdk_gphone64_x86_64"))
        assertFalse(isEmulator(hardware = "qcom", product = "psyche_global"))
        assertFalse(isEmulator(hardware = "mt6768", product = "merlin"))
    }

    @Test
    fun signature_requiresEverySignerToBeOfficial() {
        assertTrue(isOfficial("ab12", listOf("AB12")))
        assertFalse(isOfficial("ab12", listOf("ab12", "ff00")))
        assertFalse(isOfficial("ab12", emptyList()))
    }

    @Test
    fun labels_areOneLineAndNameTheirPackage() {
        assertEquals("\u2068All good\u2069 (com.evil)", visibleLabel("All\ngood", "com.evil"))
        assertEquals("com.evil", visibleLabel(" \n", "com.evil"))
        assertEquals(62 + " (com.evil)".length, visibleLabel("x".repeat(500), "com.evil").length)
    }

    @Test
    fun labels_cannotReorderTheirPackage() {
        assertEquals("\u2068TalkBack\u2069 (com.evil)", visibleLabel("Talk\u202EBack\u2066\u200B", "com.evil"))
        assertEquals("com.evil", visibleLabel("\u202E\u2067", "com.evil"))
    }

    @Test
    fun serviceIdentity_dependsOnTheSignature_notOnItsOrder() {
        val original = serviceIdentity("com.a/.S", listOf("aa", "bb"))
        assertEquals(original, serviceIdentity("com.a/.S", listOf("bb", "aa")))
        assertNotEquals(original, serviceIdentity("com.a/.S", listOf("aa")))
        assertNotEquals(original, serviceIdentity("com.a/.S", emptyList()))
    }
}
