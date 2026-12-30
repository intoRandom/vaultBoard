// core-session/src/main/kotlin/com/vaultboard/coresession/data/SecureDataAccess.kt

package com.vaultboard.coresession.data

import com.vaultboard.coredomain.data.SecureStoreOpener
import com.vaultboard.coredomain.data.SecureTransaction
import com.vaultboard.coresession.vault.SessionVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Único punto de acceso a los datos cifrados. Abre la DB dentro de una operación autenticada y
 * la cierra al terminar el bloque; ningún componente retiene repositorios ni conexión fuera de él
 * (definitions.md §5.4 — requisito del nivel High).
 *
 * El bloque corre en Dispatchers.IO: no debe tocar UI ni InputConnection. Las operaciones se
 * serializan (dos envíos simultáneos no pueden usar el mismo paso del ratchet), así que un bloque
 * no puede abrir otra transacción. Una vez empezada, la operación termina aunque se cancele el
 * caller (pantalla cerrada), y se guarda completa o no se guarda.
 */
class SecureDataAccess(
    private val vault: SessionVault,
    private val opener: SecureStoreOpener
) {
    private val mutex = Mutex()

    @Volatile
    private var startedAt = 0

    /** Dentro de una operación: la sesión se bloqueó desde que se pidió, y lo leído ya no debe conservarse. */
    internal val lockedMeanwhile: Boolean get() = vault.lockCount != startedAt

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
    suspend fun <T> withRawKey(dbKey: ByteArray, block: suspend SecureTransaction.() -> T): T {
        val requestedAt = vault.lockCount // antes de esperar turno
        return mutex.withLock {
            startedAt = requestedAt
            withContext(NonCancellable + Dispatchers.IO) {
                opener.open(dbKey).use { session -> session.atomically(block) }
            }
        }
    }
}
