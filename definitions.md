# Secure Keyboard — Documentación del Proyecto

## 1. Resumen

Teclado Android nativo orientado a privacidad, que funciona como una capa de cifrado sobre cualquier aplicación de mensajería (WhatsApp, Telegram, SMS, etc.). El teclado inserta texto directamente en la app activa sin depender de sus APIs. La aplicación no requiere Internet: cualquier medio de mensajería actúa únicamente como transporte del ciphertext.

**Enfoque del proyecto**: privacidad del contenido, no anonimato del transporte. Se asume que el medio de mensajería ya revela quién habla con quién frente a un observador externo; el objetivo es que el contenido sea indescifrable para cualquiera excepto el destinatario.

**Regla de diseño fundamental**: los dos frontends de la app — Main App (Activity) e IME (Service, teclado + panel cripto) — nunca conviven activos a la vez. Cada uno se registra como "host" ante `SessionVault`; cualquier cambio de host (incluyendo alternar entre Main App e IME) invalida la sesión activa del lado contrario.

## 2. Features principales

- Teclado Android nativo, 100% Compose, agnóstico de la app host.
- Cifrado de mensajes: texto plano cifrado antes de insertarse; detección y descifrado automático del lado receptor.
- Identidad criptográfica: par de claves X25519 por usuario, protegida con doble capa (Keystore + passphrase).
- Intercambio de identidad vía QR (handshake iniciador/secundador), unificado en dos pantallas genéricas (Crear QR / Escanear QR — ver sección 5).
- Contactos: identidad asociada a clave pública + fingerprint verificable. CRUD completo (crear vía handshake, listar, eliminar) con acciones críticas gateadas.
- Borrado de contacto implementado: `DeleteContactScreen`, gateada con `SecurityAuthBlock(CRITICAL_ACTION)`, sigue el mismo patrón que el flujo de QR.
- Modo pánico: placeholder de UI en Settings (botón deshabilitado), sin lógica implementada.
- Clipboard propio con historial (memoria + 4 entradas), sin listener persistente del sistema.
- Sistema de sesión unificado (`SessionVault`) compartido entre Main App y Teclado (IME), con timers de inactividad, invalidación por cambio de host (cualquier dirección, incluye Main App), e invalidación por bloqueo real de pantalla (`ACTION_SCREEN_OFF`).
- Wizard de configuración inicial: verifica biometría, permite elegir nivel de seguridad (Low/Medium/High), crea identidad y base de datos.
  Cambio de nivel de seguridad / passphrase unificado en un solo flujo (`SecurityUpdateController`), con UI en `ChangeSecurityScreen` (usa `MenuScreen`/`SecurityAuthBlock`).
- Sistema de componentes UI reutilizables (`MenuScreen`, `SecurityAuthBlock`, `PassphraseField`, `BottomNavBar`) que estandarizan layout, autenticación y navegación en toda la app, incluido el panel cripto del IME.
- Barra de navegación inferior en Main App (Contacts / Settings / About). Cambiar de tab desmonta la pantalla anterior, disparando su limpieza de estado transitorio automáticamente (mismo mecanismo `onDispose` de `MenuScreen`).
- Panel cripto del IME con layout de dos zonas: panel arriba (ocupa todo el espacio disponible sobre el teclado cuando está abierto), teclado/clipboard fijo abajo. Permite completar la passphrase del panel usando el propio teclado, sin que ninguna pulsación llegue al input real de la app host. El panel usa `MenuScreen` + `SecurityAuthBlock`, igual que el resto de la app.
- Permiso de cámara solicitado en runtime (`CameraPermissionGate`) antes de escanear QR.
- Feedback de descarga de QR: `Toast` de éxito/error al guardar en Downloads.

## 3. Arquitectura criptográfica

```
X25519 (acuerdo de clave por contacto)
↓
HKDF (deriva chain_key_0, dos chains independientes: send/receive)
↓
Ratchet simétrico (chain key → message key, por mensaje)
↓
AEAD (AES-GCM)
```

- Las claves privadas nunca se comparten ni se exportan.
- El ratchet provee forward secrecy hacia atrás. No cubre mensajes futuros (no hay DH ratchet completo) — limitación aceptada para el MVP.
- `ratchetMode` por contacto determina el comportamiento. Hoy solo existe `RATCHET_MODE_SYMMETRIC` (implementado). "Sin ratchet" y "ratchet completo" son future features con campo ya reservado.
- El `ratchetMode` de una conversación queda fijado por el QR `Init` del iniciador; el secundador lo hereda implícitamente al completar su lado del handshake (el wire format de `Response` no lo retransmite — no hace falta, ambos lados usan la misma lógica de todos modos mientras solo exista el modo symmetric).

### Routing tag (identificación de contacto)

- **Con ratchet**: `tag = HMAC(chain_key_receive, "routing")[:8]`. Avanza por mensaje.
- **Sin ratchet (futuro)**: `tag = HMAC(publicKey, "routing")[:8]` — estático.

Misma función (`RoutingTag.derive(key)`) en ambos casos; solo cambia qué key recibe el caller según `ratchetMode`.

### Fingerprint de contacto

Distinto de `RoutingTag` (que deriva de una chain key para enrutamiento por mensaje). `Fingerprint.of(publicKey)` (en `core-crypto`) deriva SHA-256 de la public key del contacto, truncado a 16 bytes, codificado en hex — identificador estático usado para lookup/display (`ContactEntity.fingerprint`), no para enrutamiento.

### Formato de mensaje SK1

```
SK1:<routing-tag-opaco>:<header>:<payload>
```

- Header binario fijo (10 bytes: version + ratchetMode + counter).
- `payload = nonce (12 bytes) + ciphertext AEAD`.
- Base64 URL-safe sin padding para los segmentos.
- Texto no-SK1 o malformado retorna `null` al parsear.
- **Protección contra contaminación de input**: `commitText(mensaje)` + `commitText("\n")` al insertar; al parsear se toma el primer fragmento no vacío antes de `Sk1Message.parse()`.

## 4. Modelo de seguridad: identidad, DB_KEY y niveles

### 4.1 Dos secretos, dos protecciones equivalentes

El proyecto protege **dos claves distintas**, cada una con la misma construcción de doble capa (para que ni el compromiso de Keystore ni el de la passphrase, por separado, basten):

| Secreto                                | Capa 1 (Keystore)                                                          | Capa 2 (passphrase)                                 |
| -------------------------------------- | -------------------------------------------------------------------------- | --------------------------------------------------- |
| **DB_KEY** (simétrica, abre SQLCipher) | Wrapping key con `setUserAuthenticationRequired(true)` — exige biometría   | `PassphraseEnvelopeCipher` con Argon2id(passphrase) |
| **Identity private key** (X25519)      | Wrapping key **sin** auth requerida — vive dentro de la DB ya desbloqueada | `PassphraseEnvelopeCipher` con Argon2id(passphrase) |

Regla de diseño: **la biometría solo protege el DB_KEY** (es el único gate biométrico real de la app). La identity private key, una vez dentro de la DB (que ya exigió biometría para abrirse), solo requiere passphrase — nunca un segundo prompt biométrico.

En LOW, la passphrase es `""` — mismo código, sin caso especial. En MEDIUM/HIGH es real.

**Uso de la identity private key**: siempre requiere passphrase para desenvolverse, sin excepción de nivel (Low usa `""` internamente sin pedirla al usuario). El uso de la public key nunca requiere ningún gate — se guarda en claro (`IdentityEntity.publicKey`), es la parte que se comparte por diseño (QR).

**Garantía de diseño**: un atacante con acceso completo a Keystore (ej. bypass biométrico) pero sin la passphrase no puede generar un envelope válido ni leer la DB real — la cadena `PassphraseEnvelope → WrappedKeyMaterial → secreto final` exige resolver primero la capa de passphrase (independiente de Keystore), y solo entonces la capa de Keystore aporta algo.

### 4.2 Niveles de seguridad (Low/Medium/High)

Nivel **global de la app**, no configurable por contacto. Main App y Teclado (IME) comparten un único proceso, un único vault de sesión (`SessionVault`) y un único modelo de niveles.

| Nivel      | Passphrase de usuario | Frecuencia de re-confirmación                                                                                                        |
| ---------- | --------------------- | ------------------------------------------------------------------------------------------------------------------------------------ |
| **Low**    | No (`""`)             | Solo biometría, una vez por sesión                                                                                                   |
| **Medium** | Sí                    | Biometría de entrada una vez; passphrase se re-pide solo para operaciones que usan la identity private key (ej. firmar handshake QR) |
| **High**   | Sí                    | Passphrase en cada acción crítica; DB_KEY nunca persiste entre operaciones                                                           |

**Regla unificada de gating para acciones críticas (cualquier acción que toque DB), idéntica en Main App e IME**:

- **Primer acceso** (sesión no activa): Low → biometría. Medium/High → biometría + passphrase.
- **Acciones críticas con sesión ya activa**: Low/Medium → biometría (confirma dueño del dispositivo; DB_KEY ya cacheado, nada se re-deriva). High → passphrase (DB_KEY nunca cacheado, se deriva fresco por operación).
- **Acciones que tocan la identity private key** (ej. completar handshake): siempre requieren passphrase, en los 3 niveles (Low usa `""` sin pedirla). Es la excepción documentada al patrón "solo biometría" de Medium — la identity key nunca se autentica solo con biometría, sin importar el nivel.

### 4.3 `level_app` vs `level_db`

Dos valores separados, con propósitos distintos:

- **`level_app`**: persistente, fuera de la DB (`SecurityLevelStore`, DataStore). Decide qué UI de login mostrar.
- **`level_db`**: fuente de verdad real, columna en `app_settings` dentro de la DB ya desbloqueada.

Tras cada desbloqueo exitoso, se compara ambos y `level_app` se sobreescribe silenciosamente con `level_db` si difieren (self-healing). Esta sincronización corre en el mismo paso que la carga de datos generales (ver 4.6).

### 4.4 Flujo de entrada (cada apertura de app/IME)

1. Leer `level_app`.
2. **No existe** → Wizard (sección 6).
3. **Existe** → resolver passphrase primero, biometría después (nunca al revés):
   a. Desenvolver el `PassphraseEnvelope` persistido del DB_KEY (passphrase `""` en Low) → recupera `WrappedKeyMaterial` (ciphertext + IV) en memoria.
   b. Con el IV ya disponible, se arma el `Cipher` de decrypt de Keystore.
   c. Un solo gate biométrico autentica ese Cipher.
   d. Se deriva DB_KEY raw. En Low/Medium se cachea en `SessionVault`; en High se usa una sola vez y se descarta.
   e. Sincronización `level_app`/`level_db` + carga de datos generales, en la misma transacción de DB (ver 4.6).

### 4.5 `SessionVault` — vault único compartido

`SessionVault` es el **único punto que retiene o descarta el DB_KEY y la identity key**, instanciado una sola vez a nivel `Application` (`SecureKeyboardApplication`) y compartido entre Main App e IME — no hay instancias separadas por Activity/Service.

`registerHost(packageName)` se invoca desde ambos frontends: el IME en `onStartInputView` (con el package de la app host real) y Main App en `onResume` (con su propio package). Cualquier cambio de valor invalida la sesión, sin importar cuál lado lo dispara — trata a Main App como un host más, no como un caso especial.

```kotlin
class SessionVault(private val guard: SessionGuard) {
    private var level: SecurityLevel? = null   // null hasta que se resuelve el entry flow
    private var dbKey: ByteArray? = null
    private var identityKey: ByteArray? = null
    val isSessionActive: StateFlow<Boolean>     // observable — UI reacciona a invalidación

    suspend fun <T> withDbKey(freshKeyForHighLevel: ByteArray? = null, block: suspend (ByteArray) -> T): T
}
```

- **Low/Medium**: `withDbKey(null)` reutiliza la key cacheada.
- **High**: el caller deriva la key una vez por _flujo completo_ (no por operación individual) y la reusa en múltiples llamadas a `withDbKey` dentro de ese mismo flujo — `withDbKey` **no zeroiza** el array recibido (corrección aplicada tras bug real: zeroizar en cada llamada rompía flujos con múltiples pasos DB, como crear pending + leer public key + generar QR). El caller es responsable de zeroizar la key una sola vez, al final del flujo completo, vía su propio `flowState.clear()`.
- `isSessionActive` es un `StateFlow<Boolean>` — Main App e IME lo observan y, ante invalidación (timer, pérdida de foco), simplemente reinician el flujo de entrada desde cero (sin pantallas especiales de "sesión expirada", sin intentar preservar contexto).

**Regla general de minimización**: cada consumidor carga en RAM solo lo que necesita puntualmente. El IME busca contacto por routing tag y trae un solo `ContactEntity`. Main App carga solo la proyección liviana `ContactSummary` (`id`, `name`, `ratchetMode`) para listar — nunca `publicKey`/`fingerprint` completos salvo que la operación puntual los necesite.

**Regla de limpieza de estado transitorio por pantalla**: cada pantalla que maneja material sensible transitorio (keys derivadas, datos cargados de un contacto específico a punto de eliminarse, etc.) encapsula ese estado en una clase local con un método `clear()` propio, invocado automáticamente por `MenuScreen` vía `onDispose` — garantizado sin importar cómo se abandone la pantalla (back, gesto, navegación a otra vista).

### 4.6 Datos generales — carga integrada al flujo de autenticación

`MainAppData` (contactos vía `ContactSummary`, en el futuro cualquier otro dato general) se carga **en el mismo flujo/transacción de DB que la autenticación**, nunca como un paso posterior desacoplado — porque en High no queda ningún DB_KEY disponible tras el login para hacer una segunda lectura independiente.

- `EntryController.syncLevelAndLoadMainData(mainDataController, freshKeyForHigh)`: corre en wizard, login (Main App), y al autenticar el panel crypto (IME) — un solo `withDbKey`, sincroniza `level_app`/`level_db` y puebla `MainAppData` en la misma apertura de DB.
- Cualquier mutación (crear contacto, borrar contacto, completar handshake) **actualiza y relee `MainAppData` en la misma transacción que ejecuta la mutación**, reusando el `freshDbKey` ya derivado para esa acción — nunca dispara un refresh separado que requeriría re-autenticar en High.
- `MainDataController.setData(...)` es el único punto de escritura del `StateFlow` expuesto — recibe datos ya leídos por quien tuvo la DB abierta, nunca abre su propia conexión salvo en sus propios métodos de mutación (`deleteContact`).

### 4.7 `SessionGuard` — timers de inactividad

Mecanismo único, compartido, basado en `AlarmManager.setAndAllowWhileIdle` (no exacto — la doc acepta +/- segundos de margen, evitando el permiso `SCHEDULE_EXACT_ALARM`).

- **Foreground (2 min)**: mientras Main App está en pantalla de sesión activa, o el panel crypto del IME está abierto.
- **IME background (5 min)**: IME ya autenticado, panel cerrado, mismo host activo.
- `SessionGuard.resetTimer()` se llama automáticamente dentro de cada `withDbKey` exitoso — el timer se re-arma con cualquiera sea el modo activo (`enterForegroundContext()`/`enterImeBackgroundContext()`), sin que `SessionVault` necesite saber en qué contexto corre.
- `SessionTimeoutReceiver` (BroadcastReceiver) recibe la alarma vencida y llama `sessionVault.invalidate()`.

### 4.8 Invalidación de sesión — triggers y comportamiento

| Trigger                                                    | Mecanismo                                                                                                                                                |
| ---------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Timer de inactividad vencido                               | `AlarmManager` → `SessionTimeoutReceiver` → `invalidate()`                                                                                               |
| Cambio de host (cualquier dirección, incluye Main App↔IME) | `SessionVault.registerHost(packageName)` — invalida si el valor registrado cambia; llamado por el IME en `onStartInputView` y por Main App en `onResume` |
| Bloqueo real de pantalla                                   | `BroadcastReceiver` registrado en `SecureKeyboardApplication.onCreate` para `Intent.ACTION_SCREEN_OFF` → `sessionVault.invalidate()`                     |

**Comportamiento tras invalidación**: simple, sin pantallas intermedias. `isSessionActive` cae a `false`, la UI (Main App o panel crypto del IME) observa el cambio y reinicia el flujo de entrada desde cero, como si se abriera de nuevo — no hay intento de preservar el paso en que estaba el usuario.

## 5. Intercambio QR — flujo unificado iniciador/secundador

Rediseñado en esta sesión: **dos pantallas genéricas** en vez de pantallas separadas por rol. El estado "soy iniciador o secundador" no vive en memoria local ni en persistencia — está codificado en el propio tipo de payload QR (`QrPayload.Init` vs `QrPayload.Response`), evitando inconsistencias al gestionar varios registros de contacto en paralelo o al interrumpir y retomar un flujo.

**`PendingHandshakeEntity`/DAO fueron eliminados por completo del código** (tabla, DAO, y toda referencia en `core-storage`/`HandshakeCompletionController`). El "flujo 3" (retomar tras interrupción) depende enteramente de que el usuario conserve/reciba el QR por otro medio — no hay recordatorio ni estado visible de "invitación en curso" en la UI (backlog, sección 13).

El escaneo por cámara solicita el permiso `CAMERA` en runtime antes de mostrar la vista previa (`CameraPermissionGate`, envuelve `QrScanScreen` dentro de `ScanQrScreen`).

### 5.1 `CreateQrScreen` — siempre genera un QR iniciador

1. Gate de acción crítica (`SecurityAuthBlock`, modo `CRITICAL_ACTION`).
2. Lee la public key propia, genera `QrPayload.Init(version, publicKey, ratchetMode=0)`, muestra el bitmap.
3. Botones: **Download** (a `Downloads/`, `MediaStore` en API 29+, `Environment.getExternalStoragePublicDirectory` + `WRITE_EXTERNAL_STORAGE` en API 26-28; muestra un `Toast` de éxito o error al terminar), **Share** (intent nativo `ACTION_SEND` vía `FileProvider`), **Scan QR** (navega a `ScanQrScreen` — permite continuar el flujo completo, iniciador→secundador, desde el mismo lugar).
4. Al pulsar Download/Share: se limpia el `freshDbKey` transitorio, se navega fuera, y _después_ se dispara la operación de archivo/intent — garantiza que no queda material sensible en memoria mientras dura esa operación de IO.

### 5.2 `ScanQrScreen` — escanea cualquier tipo de QR

1. Gate de acción crítica (mismo patrón).
2. Formulario: nombre de contacto (mínimo 5 caracteres, valida no-duplicado contra `MainAppData.contacts` en cliente), passphrase adicional si Medium (High reusa el passphrase ya capturado en el gate; Low no pide nada).
3. Botones **Open camera** / **Choose from gallery** — la validación de nombre/passphrase corre al pulsar uno de estos botones, no en cada tecleo; solo entonces se activa cámara o file picker. "Open camera" pasa primero por `CameraPermissionGate`, que solicita el permiso `CAMERA` si no fue concedido aún, con opción de reintentar o cancelar.
4. Al leer un payload válido:
   - Si es **`Response`**: completa el contacto directo (deriva shared secret con la public key recibida, guarda `ContactEntity`+`RatchetStateEntity`, sincroniza `MainAppData`) y termina el flujo.
   - Si es **`Init`**: completa el contacto igual que arriba, y además genera y muestra el propio `QrPayload.Response` (mismo `version` del `Init` recibido) para devolvérselo al iniciador — pantalla `RespondingAsSecondary`.

### 5.3 Flujos cubiertos

- **Flujo 1** (soy iniciador completo, todo en una sesión): Generar QR → Scan QR (desde la misma pantalla) → leo `Response` → completo.
- **Flujo 2** (escaneo un `Init` ajeno sin haber generado nada): Scan QR directo → leo `Init` → completo y genero mi `Response`.
- **Flujo 3** (retomar tras interrupción, ej. después de usar Share): Scan QR desde Contacts, sin contexto de sesión previo — funciona igual porque el payload es autocontenido, sin depender de estado persistido.

### 5.4 `HandshakeCompletionController`

Único orquestador de la mitad DB-touching del handshake — nunca toca biometría/Activities directamente.

```kotlin
suspend fun readLocalPublicKey(freshDbKeyForHigh: ByteArray? = null): ByteArray
suspend fun completeHandshake(
    contactName: String, localPublicKey: ByteArray, remotePublicKey: ByteArray,
    passphrase: String, freshDbKeyForHigh: ByteArray? = null
): MainAppData
```

`completeHandshake` desenvuelve la identity private key (passphrase-gated, transitoria, zeroizada en `finally`), deriva shared secret vía `KeyAgreement`, deriva chains iniciales vía `RatchetInit`, persiste `ContactEntity`+`RatchetStateEntity`, y devuelve `MainAppData` ya releída en la misma transacción.

(métodos de pending handshake eliminados junto con `PendingHandshakeEntity`)

## 6. Wizard de configuración inicial (implementado)

Vive únicamente en Main App. Si el IME detecta ausencia de `level_app` al pulsar el botón crypto, lanza Main App y minimiza el host que invocó el teclado.

**Flujo:**

1. `BiometricAvailability.isAvailable()` — si no hay biometría configurada, placeholder inutilizable (sin acceso a panel cripto ni Main App bajo ninguna circunstancia).
2. Selección de nivel (Low/Medium/High, radio inline con descripción).
3. `SecurityAuthBlock` (modo `SETUP_NEW`) — muestra passphrase nueva + confirmación si nivel != Low, corre validación (`PassphraseValidator`), y el gate biométrico de creación (cipher de encriptación) en un solo bloque sin pasos separados.
4. Al confirmar, en este orden:
   a. `DbKeyProvider.ensureFreshWrappingKey()` — **se ejecuta en la pantalla, antes de crear el cipher de encriptación** (fix de bug crítico: hacerlo después, dentro de `WizardController`, invalidaba el cipher ya autenticado por biometría contra una key que Keystore acababa de reemplazar — causaba bad-decrypt en cualquier acceso posterior).
   b. Generar DB_KEY, envolver con Keystore (biometric prompt), envolver de nuevo con passphrase.
   c. Abrir la DB (SQLCipher) con el DB_KEY raw recién generado.
   d. Generar identidad X25519. `IdentityKeyProvider.ensureFreshWrappingKey()` antes de envolver.
   e. Envolver private key con Keystore (sin gate biométrico), envolver de nuevo con passphrase.
   f. Insertar `IdentityEntity` y `AppSettingsEntity`.
   g. Limpiar de RAM: private key en claro, estructuras intermedias.
   h. Persistir `level_app` y el `PassphraseEnvelope` del DB_KEY.
   i. Poblar `SessionVault` con el DB_KEY (retenido si Low/Medium, descartado si High) y cargar `MainAppData`.

## 7. Fix de Keystore ante reinstalación (implementado)

**Problema original**: `ensureWrappingKeyExists()` (`if (containsAlias) return`) nunca limpiaba un alias preexistente — tras reinstalar la app (DataStore/DB se borran, pero el alias de Keystore puede sobrevivir), el wizard fallaba al intentar usar una key de Keystore que no correspondía a ningún envelope válido.

**Fix**: `IdentityKeystoreWrapper.ensureFreshWrappingKey()` — destruye el alias si existe, genera limpio. Expuesto también en `DbKeyProvider`/`IdentityKeyProvider`. Se invoca **únicamente en el wizard** (`SETUP_NEW`), nunca en login — el wizard solo corre cuando `level_app` está ausente, así que cualquier alias remanente es necesariamente basura de una instalación anterior.

**Bug secundario relacionado, ya corregido**: la llamada a `ensureFreshWrappingKey()` debe ocurrir **antes** de construir el cipher de encriptación que la biometría autentica — hacerlo después (como estaba originalmente dentro de `WizardController.completeSetup`) invalidaba el cipher ya autenticado, produciendo un ciphertext envuelto con una key inexistente.

## 8. Sistema de UI compartido

### 8.1 `MenuScreen` — shell único para pantallas y subpantallas

Reemplaza el layout ad-hoc 50/50 usado originalmente en wizard/login por un esquema de espaciado fijo, usado en **todas** las pantallas (wizard, login, About, Settings, Contacts, subpantallas de QR).

```kotlin
@Composable
fun MenuScreen(
    title: String,
    onBack: (() -> Unit)? = null,
    onDispose: (() -> Unit)? = null,
    blocks: List<@Composable () -> Unit>
)
```

- `title` grande y centrado si `onBack == null` (pantalla raíz); pequeño junto a flecha atrás si `onBack != null` (subpantalla).
- `onBack` usa `androidx.activity.compose.BackHandler`, que requiere un `LocalOnBackPressedDispatcherOwner` presente en el árbol de composición (lanza excepción si no existe ninguno). Dentro del IME, `ComposeIMEOwners` provee un `OnBackPressedDispatcherOwner` dummy para satisfacer este requisito — ese dispatcher nunca recibe eventos reales del sistema; el cierre de pantallas ahí depende del botón visual de flecha atrás y de la intercepción de gesto atrás a nivel `InputMethodService.onKeyDown`.
- `onDispose` se ejecuta vía `DisposableEffect`/`onDispose` — garantizado sin importar la causa de salida (back, gesto, cambio de tab en una futura navbar). Es el mecanismo universal de limpieza de estado transitorio sensible (keys derivadas, datos cargados puntualmente).
- `blocks`: lista de composables independientes, separados por espaciado fijo (16dp entre bloques, 32dp de padding vertical general) — sin el split 50/50 previo, que no escalaba a pantallas con contenido variable.
- Scrollable (`verticalScroll`), se adapta al espacio del contenedor padre (relevante quinado se agregue una bottom nav bar).

### 8.2 `SecurityAuthBlock` — bloque de autenticación unificado

Reemplaza la lógica de passphrase/biometría duplicada que existía por separado en wizard, login y cambio de seguridad. Un componente, cuatro modos:

```kotlin
enum class AuthBlockMode { SETUP_NEW, LOGIN, CHANGE_SECURITY, CRITICAL_ACTION }
```

| Modo              | Bloque "current"       | Bloque "new"          | Tipo de biometría                                 |
| ----------------- | ---------------------- | --------------------- | ------------------------------------------------- |
| `SETUP_NEW`       | No                     | Si nivel != Low       | Cipher (crea, encrypt)                            |
| `LOGIN`           | Si nivel != Low        | No                    | Cipher (unwrap, decrypt)                          |
| `CHANGE_SECURITY` | Si nivel actual != Low | Si nivel nuevo != Low | Cipher (unwrap)                                   |
| `CRITICAL_ACTION` | Solo si nivel == High  | No                    | Cipher si High; simple (sin cipher) si Low/Medium |

Todos los bloques aplicables se muestran **simultáneamente** (sin pasos secuenciales tipo wizard) — un solo botón "Continue" ejecuta, en orden: validar "new" (client-side) → resolver "current" (desenvolver envelope) → biometría correspondiente → `onReady(...)` con el resultado ya autorizado.

**Caso especial `CRITICAL_ACTION` + Low/Medium**: sin ningún bloque visible que mostrar (no hay passphrase que pedir), el gate se dispara automáticamente al entrar (`LaunchedEffect`), sin esperar tap en "Continue" — evita un paso vacío sin sentido. Si falla, aparece un botón "Retry" explícito en vez de reintentar en loop silencioso.

Devuelve `AuthBlockResult.Ready(currentPassphrase, newPassphrase, authenticatedCipher, currentInnerWrapped, freshDbKey)` — el caller decide qué hacer con cada campo según su propio flujo (ej. `CRITICAL_ACTION` usa `freshDbKey` directo; `SETUP_NEW`/`CHANGE_SECURITY` usan `authenticatedCipher`+`currentInnerWrapped` para que su propio controller haga el unwrap).

### 8.3 `PassphraseField`

Input reusable con máscara (`PasswordVisualTransformation`) y toggle de visibilidad (ícono ojo). Usado en todos los puntos donde se pide passphrase.

### 8.4 Tema — fix de contraste en modo oscuro

`SecureKeyboardTheme` envuelve el contenido en un `Surface(color = MaterialTheme.colorScheme.background)` — sin esto, `Text()` sin color explícito resolvía a negro puro en cualquier tema (nada derivaba `LocalContentColor` sin un `Surface`/`Scaffold` en el árbol). **Sin** `Modifier.fillMaxSize()` en ese `Surface` — necesario para que el IME no reclame toda la altura disponible (el sistema espera que el contenido determine su propio tamaño).

## 9. Flujo de cambio de nivel de seguridad / passphrase

Unificado en un solo controlador y una sola pantalla — "cambiar passphrase" es simplemente el caso donde el nivel nuevo es igual al actual.

**`SecurityUpdateController`**: resuelve el envelope actual (si aplica), re-envuelve DB_KEY e identity key con la nueva passphrase, actualiza `level_app`/`level_db`, y **siempre invalida la sesión** al final — nunca muta la sesión viva en curso, fuerza volver a entrar con el esquema nuevo ya aplicado.

**`ChangeSecurityScreen`**: usa `MenuScreen` + `SecurityAuthBlock(mode = CHANGE_SECURITY)`. Flujo: selección de nivel (radio buttons) → autenticación vía `SecurityAuthBlock` (resuelve passphrase actual/nueva + biometría) → aplicación vía `SecurityUpdateController.applyNewSecurity`.

## 10. Seguridad — mecanismos y remediaciones

| Área                                 | Mecanismo                                                              | Remediación / detalle                                                                                                                                                       |
| ------------------------------------ | ---------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | --- |
| DB_KEY                               | Keystore (biometría) + `PassphraseEnvelopeCipher` (passphrase)         | Doble capa; sin passphrase correcta, AEAD falla antes de llegar a Keystore                                                                                                  |
| Identity private key                 | Keystore (sin auth) + `PassphraseEnvelopeCipher` (passphrase)          | Misma doble capa que DB_KEY; protegida sin depender de un segundo prompt biométrico                                                                                         |
| Storage de contactos/identidad       | SQLCipher (AES)                                                        | Gateado por DB_KEY                                                                                                                                                          |
| Sesión compartida                    | `SessionVault` único, timers `AlarmManager`, `ProcessLifecycleOwner`   | Invalidación proactiva sin servicios corriendo en background; ver sección 4.7/4.8                                                                                           |
| Keystore tras reinstalación          | `ensureFreshWrappingKey()`                                             | Limpia alias huérfano antes de generar, solo en wizard; ver sección 7                                                                                                       |
| Material transitorio en RAM          | `flowState.clear()` por pantalla, disparado por `MenuScreen.onDispose` | Cualquier `ByteArray` sensible (freshDbKey, passphrase tipeada, identity key desenvuelta) se zeroiza al salir de la pantalla que lo generó, sin importar la causa de salida |
| Clipboard                            | Solo ciphertext lo toca                                                | El plaintext de respuesta se compone dentro del panel, nunca pasa por el clipboard del sistema                                                                              |
| Pantalla                             | `FLAG_SECURE`                                                          | Validado sobre el overlay del IME                                                                                                                                           |
| Backups                              | `allowBackup=false`                                                    | Sin export de claves de Keystore a backups en la nube                                                                                                                       |
| Modo pánico                          | UI placeholder (botón deshabilitado)                                   | Sin lógica implementada                                                                                                                                                     |
| Root/instrumentación runtime         | Verificación mínima (no bloqueante)                                    | Pendiente                                                                                                                                                                   |
| Passphrase brute-force               | KDF lenta (Argon2id)                                                   | Sin oráculo de verificación                                                                                                                                                 |
| Accesibilidad (panel cripto)         | Sin soporte a `AccessibilityService` de terceros                       | Pendiente, requisito duro antes de construir `CryptoPanelView` final                                                                                                        |
| Bloqueo real de pantalla             | BroadcastReceiver de ACTION_SCREEN_OFF                                 | Invalida sesión independientemente del frontend activo (Main App o IME)                                                                                                     |
| Aislamiento de BiometricGateActivity | taskAffinity="" + launchMode="singleInstance" + excludeFromRecents     | Evita que el otro frontend (Main App) reaparezca detrás del prompt biométrico                                                                                               |
| Permiso de cámara                    | Solicitado en runtime vía CameraPermissionGate                         | Requerido antes de mostrar la vista previa de escaneo QR                                                                                                                    |     |

## 11. Estructura del proyecto (módulos Gradle) — actualizada

```
secure-keyboard/
├── app/
│   ├── ime/           # Teclado: layout Compose, IME service, modos, clipboard,
│   │                    CryptoPanelHost (panel crypto embebido — ocupa el espacio superior
│   │                    completo cuando está abierto, sobre teclado/clipboard fijo abajo;
│   │                    usa MenuScreen + SecurityAuthBlock), ComposeIMEOwners (Lifecycle/
│   │                    ViewModelStore/SavedStateRegistry/OnBackPressedDispatcher owners
│   │                    manuales para Compose dentro de un Service)
│   ├── panel/         # ClipboardAccess/History/Inspector, CryptoPanelController, TextInserter
│   ├── session/       # SecureKeyboardApplication (dueño único de SessionVault/SessionGuard/
│   │                    MainDataController; registra BroadcastReceiver de ACTION_SCREEN_OFF),
│   │                    SessionVault, SessionGuard, SessionTimeoutReceiver, EntryController,
│   │                    CriticalActionGate, MainAppData, MainDataController (+deleteContact),
│   │                    SecurityUpdateController, WizardController, PassphraseValidator,
│   │                    OnboardingWizardScreen, LoginScreen, ChangeSecurityScreen (MenuScreen/
│   │                    SecurityAuthBlock), AboutScreen, SettingsScreen (navegación a
│   │                    ChangeSecurityScreen), ContactsScreen (+ navegación a
│   │                    DeleteContactScreen), DeleteContactScreen, MainActivity (+ bottom nav
│   │                    bar, registra host en onResume),
│   │                    BiometricGateActivity, BiometricGateChannel, BiometricAvailability,
│   │                    SecurityLevelStore, SecurityLevel (enum)
│   ├── ui/components/ # MenuScreen, SecurityAuthBlock (+ AuthBlockMode, AuthBlockResult),
│   │                    PassphraseField, BottomNavBar (+ MainTab enum) — componentes
│   │                    compartidos entre Main App e IME
│   ├── ui/qr/ # CreateQrScreen (+ toast de descarga), ScanQrScreen (+
│   │                    CameraPermissionGate), CameraPermissionGate,
│   │                    HandshakeCompletionController, QrCodeGenerator, QrCodeReader,
│   │                    QrImagePicker, QrScanScreen
│   ├── ui/theme/      # SecureKeyboardTheme (system color + Surface fix, sección 8.4)
│   └── test/ # StorageTestActivity, CryptoTestActivity
├── core-crypto/       # X25519, ratchet, HKDF, AEAD, RoutingTag, Fingerprint (nuevo)
├── core-keystore/     # IdentityKeystoreWrapper (+ ensureFreshWrappingKey),
│   │                    BiometricUnlock (+ authenticateSimple, sin CryptoObject)
├── core-storage/      # Room+SQLCipher, DbKeyProvider, IdentityKeyProvider, PassphraseEnvelopeCipher,
│   │                    entidades + DAOs (ContactDao +getAllSummaries/+deleteById)
├── core-format/       # QrPayload, Sk1Header/Sk1Message/Base64Codec
└── core-panic/        # Placeholder, sin implementar

```

**AndroidManifest.xml** — cambios de esta sesión:

- `<uses-permission android:name="android.permission.CAMERA" />` + `<uses-feature android:name="android.hardware.camera" android:required="true" />`
- `BiometricGateActivity`: `android:taskAffinity=""` y `android:launchMode="singleInstance"` — aísla su task del de Main App, evitando que ambos frontends terminen visibles a la vez tras el prompt biométrico.

## 12. Estado actual del proyecto

### Funcional y completo

- Sistema de sesión compartido (`SessionVault`/`SessionGuard`/`SecureKeyboardApplication`), con timers de inactividad, invalidación por cambio de host (Main App e IME por igual) y por bloqueo real de pantalla.
- Fix de Keystore ante reinstalación (`ensureFreshWrappingKey()`).
- Sistema de UI compartido: `MenuScreen`, `SecurityAuthBlock` (4 modos), `PassphraseField`, `BottomNavBar`. Usado consistentemente en Wizard, Login, Contacts, Settings, ChangeSecurityScreen, DeleteContactScreen, y el panel cripto del IME.
- Main App: `AboutScreen`, `SettingsScreen` (con navegación a `ChangeSecurityScreen`), `ContactsScreen` (lista, alta vía QR, borrado con confirmación gateada), navegación por `BottomNavBar` (Contacts/Settings/About).
- Flujo de contactos/QR completo: `CreateQrScreen`+`ScanQrScreen`, unificados por tipo de payload, cubre los 3 flujos de la sección 5.3, probado en los 3 niveles de seguridad. Permiso de cámara solicitado en runtime. Descarga de QR con feedback de éxito/error.
- Carga de `MainAppData` integrada al flujo de autenticación (wizard, login, auth del panel cripto).
- Panel cripto del IME: layout de dos zonas (panel arriba ocupando el espacio disponible, teclado/clipboard fijo abajo), toggle de apertura/cierre independiente del ciclo de sesión, entrada de teclas/clipboard redirigida exclusivamente al panel cuando está abierto (nunca al input real del host), gesto atrás cierra solo el panel (no el teclado), reset a paneles por defecto al ocultar el teclado, re-chequeo de sesión activa cada vez que se reabre el panel.

### Pendiente

1. **Contenido real del panel cripto desbloqueado**: hoy `CryptoPanelPlaceholder` es un texto estático. Falta la funcionalidad central — detectar contactos por routing tag, cifrar/insertar texto SK1 en el host, detectar y descifrar mensajes SK1 entrantes.
2. **Estrategia de migración Room real**: el proyecto usa reinstalación limpia en dev ante cambios de schema; falta definir migraciones (`Migration`) reales o un `fallbackToDestructiveMigration()` explícito para producción.
3. **Traducción restante**: strings en español remanentes fuera de los archivos ya traducidos.
4. **Accesibilidad del panel cripto**: restricción de `AccessibilityService` de terceros — requisito duro antes de dar el panel por completo.
5. **Runtime permission `WRITE_EXTERNAL_STORAGE`** para Download en API 26-28 — declarado en manifest, nunca solicitado en runtime (no bloqueante: `MediaStore` ya cubre API 29+ sin permisos).
6. **Revisión de edge cases de invalidación de sesión**: ventana flotante, comportamiento exacto al cambiar entre dos apps de mensajería con el teclado abierto en ambas.
7. **Panic mode (`core-panic`)** — placeholder puro, sin lógica.
8. **Confirmación visual/UX de `DeleteContactScreen`** — funcional, sin pulido de diseño final.

## 13. Pendientes generales del proyecto (backlog, no bloqueantes)

- Handshake asíncrono robusto — con `PendingHandshakeEntity` eliminado, el "flujo 3" (retomar tras interrupción) depende enteramente de que el usuario conserve/reciba el QR por otro medio; no hay recordatorio ni estado visible de "invitación en curso" en la UI.
- Modos de ratchet "sin ratchet" y "ratchet completo" (Double Ratchet real).
- Modo pánico (`core-panic`).
- Rotación del par de identidad raíz.
- Minimización fina de memoria en niveles Medium/High.
- Restricción de accesibilidad en el input del panel cripto — requisito duro para `CryptoPanelView` final.
- Verificación de root (mínima, no bloqueante).
- Fork de AOSP LatinIME — evaluar solo si el producto lo justifica.
