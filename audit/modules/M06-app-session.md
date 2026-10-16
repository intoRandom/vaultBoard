# M06 · app-session (sesión, entrada y controladores)
**Prefijo:** SES · **Rutas:** `app/**/session/**` (excepto composables de pantallas), `SecureKeyboardApplication`, receivers
**Contexto:** schemas de `core-format`, `core-crypto`, `core-keystore`, `core-storage` · **Doc:** `docs-extracts/M06-app-session.md`
**Dividir si es grande:** `M06-a` (SessionVault, SessionGuard, Receiver, Application) · `M06-b` (EntryController, MainDataController) · `M06-c` (SecurityUpdateController, WizardController, SecurityLevelStore, BiometricGate*).
**Revisión humana obligatoria de `SessionVault` tras la pasada 2.**

## Checklist
- SES-01 `SessionVault`: races entre `invalidate()` y `withDbKey` en vuelo (mutex, `@Volatile`, atomicidad).
- SES-02 Uso de keys ya zeroizadas; copias de DB_KEY retenidas; `adoptUnlockedDbKey` (¿copia o referencia?).
- SES-03 Contrato High: quién zeroiza el array `freshKeyForHighLevel`; todos los caminos incl. excepción/cancelación.
- SES-04 `isSessionActive` nunca `true` en High; transición de nivel durante sesión.
- SES-05 `registerHost`: origen del `packageName`, comparación, null/vacío, multi-ventana; invalida ambas direcciones.
- SES-06 `SessionGuard`: tipo de alarma (`ELAPSED_REALTIME` vs `RTC`), cancelación/reprogramación, 2 min/5 min, estados dobles.
- SES-07 `PendingIntent` con `FLAG_IMMUTABLE`; `SessionTimeoutReceiver` exportado o no, validación del intent.
- SES-08 `ACTION_SCREEN_OFF`: registro dinámico, ciclo de vida, fugas, dónde se registra (Application/Service).
- SES-09 `level_app` (DataStore) vs `level_db`: política ante desincronización (fallar cerrado), downgrade de nivel.
- SES-10 `EntryController`/`MainDataController`: DB abierta y cerrada **dentro** de cada `withDbKey`; sin DAOs/conexiones retenidos; `finally`.
- SES-11 `MainAppData`: contenido sensible expuesto en `StateFlow`; ciclo de vida del estado tras invalidar.
- SES-12 `SecurityUpdateController`: atomicidad del re-wrapping (cambio de passphrase/nivel), estados intermedios, fallo a mitad.
- SES-13 `WizardController`: generación de DB_KEY/identidad con `SecureRandom`; fallo parcial deja estado inconsistente; `ensureFreshWrappingKey` solo aquí.
- SES-14 `BiometricGateActivity/Channel`: exportación, canal entre componentes (qué viaja), resultado spoofable.
- SES-15 Passphrase como `String` en controladores; logs/excepciones con secretos.
- SES-16 Corrutinas: scopes, `Dispatchers`, cancelación y limpieza.

## Schema debe incluir
`SessionVault`, `SessionGuard`, controladores (firmas), componentes Android con `@exported`, `@requires`, `@zeroizes`, `@mutates`, `@contract`.
