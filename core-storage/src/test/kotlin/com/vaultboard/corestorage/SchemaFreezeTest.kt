// core-storage/src/test/kotlin/com/vaultboard/corestorage/SchemaFreezeTest.kt

package com.vaultboard.corestorage

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Un esquema publicado no cambia: los usuarios ya tienen esa DB. Si este test falla al modificar una
 * entidad, no hay que actualizar el hash, sino subir la versión y escribir su migración.
 */
class SchemaFreezeTest {

    private val frozen = mapOf(
        1 to "e1ef590782b3ef1a5c06459f8056fa75",
        2 to "6e71b4c229ca8a976a1fa0066d7fe514",
        3 to "c2d3da07de7f7dd0370cf4ea613438d2",
        4 to "127875be943196e0689c0bcecc89ba1d",
        5 to "c595aa24e09cf66990a476cbc34dc092",
        6 to "6654a2e7f50ba2e8475ea12054409302",
        7 to "b8ebd74727496565bd51bafa21e7b3d1",
        8 to "8d328fd5ec39d7108d5335685ef1a02a",
        9 to "d5746df8615a8a182d5a0920ca7783fb",
        10 to "0a0ff8ee3322ea100290fb74aaaa0c97"
    )

    @Test
    fun publishedSchemas_neverChange() {
        val directory = File("schemas/${SecureDatabase::class.java.name}")
        val hash = Regex("\"identityHash\": \"([0-9a-f]+)\"")
        val current = directory.listFiles().orEmpty().associate { file ->
            file.nameWithoutExtension.toInt() to hash.find(file.readText())!!.groupValues[1]
        }
        assertEquals(frozen.toSortedMap(), current.toSortedMap())
    }

    @Test
    fun everyVersion_hasItsMigration() {
        assertEquals(frozen.keys.max(), SecureDatabase.VERSION)
        val steps = ALL_MIGRATIONS.map { it.startVersion to it.endVersion }
        assertEquals((1 until SecureDatabase.VERSION).map { it to it + 1 }, steps)
    }
}
