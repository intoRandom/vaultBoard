// core-session/src/main/kotlin/com/vaultboard/coresession/vault/SessionVault.kt

package com.vaultboard.coresession.vault

import com.vaultboard.coredomain.model.SecurityLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

data class HostContext(val packageName: String, val timestamp: Long)

/**
 * La sesión se bloqueó mientras se usaba o se abría. Es una cancelación, no un fallo que mostrar: quien
 * bloqueó ya decide qué se ve.
 */
class LockedException : CancellationException("Sesión bloqueada")

/**
 * Unified session vault, shared by Main App and IME via SessionComponents. Pure state/
 * decision logic — no UI, no biometric prompting. Owns DB_KEY's lifetime, the single-focus host rule, and delegates inactivity timing to SessionGuard.
 *
 * level starts unresolved (null) — the vault is constructed once at process start, before entry
 * flow has read level_app. UI reacts to [invalidations] by simply
 * re-running the entry flow, no special-casing. Usar solo en el hilo principal.
 */
class SessionVault(private val guard: SessionGuard) {

    private var level: SecurityLevel? = null
    private var dbKey: ByteArray? = null
    private var activeHostContext: HostContext? = null

    private val _isSessionActive = MutableStateFlow(false)
    val isSessionActive: StateFlow<Boolean> = _isSessionActive

    private val _invalidations = MutableSharedFlow<LockReason>(extraBufferCapacity = 1)

    /**
     * Un aviso por cada [invalidate]. Para quien conserva una key propia en High (panel cripto):
     * ahí [isSessionActive] nunca llega a true, así que no sirve como señal.
     */
    val invalidations: SharedFlow<LockReason> = _invalidations

    /**
     * Cuántas veces se ha bloqueado. Quien pide la huella lo anota antes: si al terminar es otro, hubo un
     * bloqueo entretanto y lo obtenido no vale.
     */
    @Volatile
    var lockCount = 0
        private set

    /** Borra los datos que comparte todo el proceso. Va dentro de [invalidate]: no espera a ninguna pantalla. */
    var onLocked: () -> Unit = {}

    init {
        guard.onExpired = { invalidate(LockReason.INACTIVITY) }
    }

    val currentLevel: SecurityLevel?
        get() = level

    fun registerHost(packageName: String, timestamp: Long = System.currentTimeMillis()): Boolean {
        val previous = activeHostContext
        val displaced = previous != null && previous.packageName != packageName
        if (displaced) invalidate(LockReason.LEFT_APP)
        activeHostContext = HostContext(packageName, timestamp)
        return displaced
    }

    /** [packageName] es la app a la que pertenece la sesión actual. */
    fun isHost(packageName: String?): Boolean = packageName != null && activeHostContext?.packageName == packageName

    fun setLevel(newLevel: SecurityLevel) {
        level = newLevel
    }

    /**
     * Abre la sesión tras autenticarse (configuración inicial o login). [startedAt]: [lockCount] al empezar.
     * False, con la key borrada, si se bloqueó desde entonces o si el nivel es High, que nunca la conserva.
     */
    fun adoptUnlockedDbKey(rawDbKey: ByteArray, startedAt: Int): Boolean {
        if (level == SecurityLevel.HIGH || startedAt != lockCount) {
            rawDbKey.fill(0)
            return false
        }
        dbKey?.fill(0)
        dbKey = rawDbKey
        _isSessionActive.value = true
        guard.enterForegroundContext() // nunca hay una key guardada sin límite de tiempo
        return true
    }

    /**
     * For High, the caller owns the fresh key's lifecycle end-to-end (doc: derive once per flow,
     * reuse across every DB touch in that flow, zeroize once when the whole flow ends) — this no
     * longer zeroizes the passed-in array itself, since callers frequently reuse the same key across
     * several sequential withDbKey calls within one authenticated screen/flow.
     */
    suspend fun <T> withDbKey(freshKeyForHighLevel: ByteArray? = null, block: suspend (ByteArray) -> T): T {
        if (guard.expireIfDue()) throw LockedException()
        if (level == SecurityLevel.HIGH) {
            val key = freshKeyForHighLevel
                ?: throw IllegalStateException("High level requires a freshly derived key per operation")
            return withKeyCopy(key, block)
        }

        val key = dbKey ?: throw IllegalStateException("Session not unlocked")
        return withKeyCopy(key, block)
    }

    /**
     * El bloque corre en otro hilo: recibe una copia propia para que invalidate() (o el caller en
     * High) pueda zeroizar el original sin corromper una operación ya en curso.
     */
    private suspend fun <T> withKeyCopy(key: ByteArray, block: suspend (ByteArray) -> T): T {
        val copy = key.copyOf()
        try {
            val result = block(copy)
            guard.resetTimer()
            return result
        } finally {
            copy.fill(0)
        }
    }

    fun invalidate(reason: LockReason) {
        lockCount++
        dbKey?.fill(0)
        dbKey = null
        // activeHostContext se conserva: si se borrara, una sesión nueva abierta tras el timeout
        // sobreviviría al siguiente cambio de app.
        guard.cancel()
        _isSessionActive.value = false
        onLocked()
        _invalidations.tryEmit(reason)
    }

    /**
     * [packageName] pasó a segundo plano. Android puede avisar tarde: si otra app ya es el host, la
     * sesión actual es suya y no se toca (la anterior se invalidó en [registerHost]).
     */
    fun releaseHost(packageName: String, reason: LockReason) {
        if (activeHostContext?.packageName == packageName) invalidate(reason)
    }
}
