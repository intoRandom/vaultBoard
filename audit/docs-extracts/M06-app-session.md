# Extracto de documentación — M06 app-session
Fuente: §4.2, §4.3, §4.4, §4.6, §4.7 y §7. Tratar como hipótesis a verificar contra el código.

## §4.2 · Niveles de seguridad (Low/Medium/High)

Nivel global de la app. Main App y Teclado (IME) comparten `SessionVault` y un único modelo de niveles.

| Nivel      | Passphrase de usuario | Frecuencia de re-confirmación                                                                              |
| ---------- | --------------------- | ---------------------------------------------------------------------------------------------------------- |
| **Low**    | No (`""`)             | Solo biometría, una vez por sesión                                                                         |
| **Medium** | Sí                    | Biometría de entrada una vez; passphrase se re-pide solo para operaciones que usan la identity private key |
| **High**   | Sí                    | Passphrase en cada acción crítica; DB_KEY nunca persiste entre operaciones                                 |

## §4.3 · `level_app` vs `level_db`

`level_app` (DataStore, decide qué UI mostrar) y `level_db` (columna en `app_settings`, fuente de verdad). Tras cada desbloqueo exitoso se sincronizan (self-healing).

## §4.4 · `SessionVault` — vault único compartido

Único punto que retiene o descarta DB_KEY e identity key, instanciado a nivel `Application`, compartido entre Main App e IME.

```kotlin
class SessionVault(private val guard: SessionGuard) {
    val isSessionActive: StateFlow<Boolean>
    fun registerHost(packageName: String): Boolean
    fun adoptUnlockedDbKey(rawDbKey: ByteArray)
    suspend fun <T> withDbKey(freshKeyForHighLevel: ByteArray? = null, block: suspend (ByteArray) -> T): T
    fun invalidate()
}
```

- **Low/Medium**: `withDbKey(null)` reutiliza la key cacheada.
- **High**: nunca cachea nada; `isSessionActive` nunca queda `true` bajo este nivel. El caller deriva la key una vez por flujo completo y la reusa en múltiples llamadas a `withDbKey` dentro de ese mismo flujo (`withDbKey` no zeroiza el array recibido — responsabilidad del caller, al final del flujo).
- Cada consumidor de la DB (`EntryController`, `MainDataController`, `CryptoPanelController`) abre y cierra su propia instancia de `SecureDatabase` **dentro** de cada `withDbKey` — nunca se mantiene una conexión ni DAOs como estado persistente entre llamadas. Esto es lo que permite que High funcione correctamente (ningún componente retiene la key ni la DB más allá de la operación autenticada).
- `isSessionActive` es `StateFlow<Boolean>` — ante invalidación, la UI simplemente reinicia el flujo de entrada desde cero.

## §4.6 · `SessionGuard` — timers de inactividad

Basado en `AlarmManager.setAndAllowWhileIdle`. Foreground (2 min) mientras hay pantalla de sesión activa o panel crypto abierto; IME background (5 min) con IME ya autenticado, panel cerrado, mismo host activo.

## §4.7 · Invalidación de sesión — triggers

| Trigger                              | Mecanismo                                                                       |
| ------------------------------------ | ------------------------------------------------------------------------------- |
| Timer de inactividad vencido         | `AlarmManager` → `SessionTimeoutReceiver` → `invalidate()`                      |
| Cambio de host (cualquier dirección) | `SessionVault.registerHost(packageName)`                                        |
| Bloqueo real de pantalla             | `BroadcastReceiver` de `Intent.ACTION_SCREEN_OFF` → `sessionVault.invalidate()` |

## §7 · Wizard de configuración inicial

Vive únicamente en Main App. Verifica biometría disponible, permite elegir nivel de seguridad, corre `SecurityAuthBlock(SETUP_NEW)`, genera DB_KEY e identidad X25519 con doble envoltura (Keystore + passphrase), y puebla `SessionVault`/`MainAppData` en el mismo flujo.

`IdentityKeystoreWrapper.ensureFreshWrappingKey()` limpia cualquier alias de Keystore huérfano antes de generar uno nuevo — solo se invoca en el wizard, nunca en login.

## §2 · Feature relacionada
- Cambio de nivel de seguridad / passphrase unificado en un solo flujo (`SecurityUpdateController`), con UI en `ChangeSecurityScreen`.