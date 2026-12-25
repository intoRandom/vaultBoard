// core-session/src/main/kotlin/com/vaultboard/coresession/vault/SessionGuard.kt

package com.vaultboard.coresession.vault

/** Avisa al llegar la hora límite, en el reloj de elapsedRealtime. Solo hay una vigente. */
internal interface TimeoutAlarm {
    fun schedule(deadline: Long, onTime: () -> Unit)
    fun cancel()
}

/**
 * Tiempo de inactividad de la sesión, uno solo por proceso (definitions.md §5.7). Lógica pura; la espera la
 * hace [TimeoutAlarm]. La hora límite se guarda y se compara con el reloj antes de renovarla: aunque el
 * aviso llegue tarde, una sesión vencida nunca se renueva.
 *
 * El modo dice qué tiempo se aplica; lo cambia quien está en pantalla. Usar solo en el hilo principal.
 */
class SessionGuard internal constructor(
    private val timeOf: (LockTime) -> Long,
    private val alarm: TimeoutAlarm,
    private val now: () -> Long
) {

    private enum class Mode(val time: LockTime?) {
        NONE(null), FOREGROUND(LockTime.INACTIVITY), IME_BACKGROUND(LockTime.KEYBOARD_SESSION)
    }

    private var mode: Mode = Mode.NONE
    private var paused = false
    private var deadline: Long? = null

    /** Lo pone [SessionVault]: bloquea. */
    internal var onExpired: () -> Unit = {}

    fun enterForegroundContext() = enter(Mode.FOREGROUND)

    fun enterImeBackgroundContext() = enter(Mode.IME_BACKGROUND)

    private fun enter(newMode: Mode) {
        expireIfDue()
        mode = newMode
        arm()
    }

    /** Hubo actividad: el plazo vuelve a empezar, salvo que ya hubiera vencido. */
    fun resetTimer() {
        if (!expireIfDue()) arm()
    }

    /** Bloquea si ya pasó la hora límite. */
    fun expireIfDue(): Boolean {
        if (now() < (deadline ?: return false)) return false
        deadline = null
        onExpired()
        return true
    }

    /** Mientras dura una LockException cuenta el límite de esta; al terminar, el plazo empieza de cero. */
    internal fun pause() {
        expireIfDue()
        paused = true
        disarm()
    }

    internal fun resume() {
        paused = false
        arm()
    }

    fun cancel() {
        mode = Mode.NONE
        disarm()
    }

    private fun arm() {
        val time = mode.time
        if (paused || time == null) return
        val newDeadline = now() + timeOf(time)
        deadline = newDeadline
        alarm.schedule(newDeadline) { expireIfDue() }
    }

    private fun disarm() {
        deadline = null
        alarm.cancel()
    }
}
