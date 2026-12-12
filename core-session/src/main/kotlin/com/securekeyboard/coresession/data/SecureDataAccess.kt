// core-session/src/main/kotlin/com/securekeyboard/coresession/data/SecureDataAccess.kt

package com.securekeyboard.coresession.data

import com.securekeyboard.coresession.vault.SessionVault

import com.securekeyboard.coredomain.data.SecureStoreOpener
import com.securekeyboard.coredomain.data.SecureTransaction

/**
 * Único punto de acceso a los datos cifrados. Abre la DB dentro de una operación autenticada y
 * la cierra al terminar el bloque; ningún componente retiene repositorios ni conexión fuera de él
 * (definitions.md §4.4 — requisito del nivel High).
 */
class SecureDataAccess(
    private val vault: SessionVault,
    private val opener: SecureStoreOpener
) {
    /**
     * Operación con la DB_KEY de la sesión. Low/Medium: [freshKeyForHigh] = null, usa la key
     * cacheada. High: el caller pasa la key derivada para este flujo y la zeroiza al terminarlo.
     */
    suspend fun <T> transaction(
        freshKeyForHigh: ByteArray? = null,
        block: suspend SecureTransaction.() -> T
    ): T = vault.withDbKey(freshKeyForHigh) { dbKey -> withRawKey(dbKey, block) }

    /**
     * Para los flujos que manejan una DB_KEY propia fuera de la sesión (wizard, cambio de
     * seguridad). El caller es dueño de la key y la zeroiza.
     */
    suspend fun <T> withRawKey(dbKey: ByteArray, block: suspend SecureTransaction.() -> T): T =
        opener.open(dbKey).use { session -> session.block() }
}
