# Secure Keyboard — Documentación del Proyecto

## 1. Resumen

Teclado Android nativo orientado a privacidad, que funciona como una capa de cifrado sobre cualquier aplicación de mensajería (WhatsApp, Telegram, SMS, etc.). El teclado inserta texto directamente en la app activa sin depender de sus APIs. La aplicación no requiere Internet: cualquier medio de mensajería actúa únicamente como transporte del ciphertext.

**Enfoque del proyecto**: privacidad del contenido, no anonimato del transporte. Se asume que el medio de mensajería ya revela quién habla con quién frente a un observador externo; el objetivo es que el contenido sea indescifrable para cualquiera excepto el destinatario.

**Regla de diseño fundamental**: los dos frontends de la app — Main App (Activity) e IME (Service, teclado + panel cripto) — nunca conviven activos a la vez. Cada uno se registra como "host" ante `SessionVault`; cualquier cambio de host (incluyendo alternar entre Main App e IME) invalida la sesión activa del lado contrario.

## 2. Features principales

- Teclado Android nativo, 100% Compose, agnóstico de la app host.
- Cifrado de mensajes: texto plano cifrado antes de insertarse; detección y descifrado automático del lado receptor.
- Identidad criptográfica: par de claves X25519 por usuario, protegida con doble capa (Keystore + passphrase).
- Intercambio de identidad vía QR (handshake iniciador/secundador), unificado en dos pantallas genéricas (Crear QR / Escanear QR).
- Contactos: identidad asociada a clave pública + fingerprint verificable. CRUD completo (crear vía handshake, listar, eliminar) con acciones críticas gateadas.
- Borrado de contacto implementado: `DeleteContactScreen`, gateada con `SecurityAuthBlock(CRITICAL_ACTION)`.
- Modo pánico: placeholder de UI en Settings (botón deshabilitado), sin lógica implementada.
- Clipboard propio con historial (memoria + 4 entradas), sin listener persistente del sistema.
- Sistema de sesión unificado (`SessionVault`) compartido entre Main App y Teclado (IME), con timers de inactividad, invalidación por cambio de host, e invalidación por bloqueo real de pantalla (`ACTION_SCREEN_OFF`).
- Wizard de configuración inicial: verifica biometría, permite elegir nivel de seguridad (Low/Medium/High), crea identidad y base de datos.
- Cambio de nivel de seguridad / passphrase unificado en un solo flujo (`SecurityUpdateController`), con UI en `ChangeSecurityScreen`.
- Sistema de componentes UI reutilizables (`MenuScreen`, `SecurityAuthBlock`, `PassphraseField`, `BottomNavBar`) usado en toda la app, incluido el panel cripto del IME.
- Barra de navegación inferior en Main App (Contacts / Settings / About).
- **Panel cripto del IME — funcional end-to-end**: detecta el mensaje SK1 en el clipboard del sistema, identifica al contacto emisor por routing tag, descifra el contenido, y permite cifrar y enviar una respuesta (o un mensaje nuevo) directamente al input activo de la app host. Ver sección 5 para el detalle del flujo.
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
- `ratchetMode` por contacto determina el comportamiento. Hoy solo existe `RATCHET_MODE_SYMMETRIC` (implementado, incluyendo cifrado y descifrado reales). "Sin ratchet" y "ratchet completo" son future features con campo ya reservado.

### Primitivas implementadas (`core-crypto`)

- **`SymmetricRatchet`**: avanza la chain key un paso por mensaje vía HMAC-SHA256, derivando una message key distinta por paso (`advance()`), sin reconstrucción hacia atrás (backward secrecy). `currentChainKey()` permite leer el estado sin avanzar, usado para derivar el routing tag antes de consumir el paso.
- **`RoutingTag`**: `HMAC(chainKey, "routing")[:8 bytes]`. Deriva del estado actual de la chain (antes de `advance()`), reutilizando material ya producido por el ratchet.
- **`AeadCipher`**: AES-GCM sobre la message key derivada por paso. Nonce aleatorio de 96 bits por mensaje (no basado en contador), evitando reuso ante desincronización. Falla (excepción) ante autenticación inválida, sin resultado parcial.

### Motor de mensajería (`core-messaging`)

`MessageEngine` concentra identificar remitente, cifrar y descifrar; es Kotlin puro (sin DB ni UI): recibe `Contact` + `RatchetState` ya cargados y devuelve el resultado junto con el **estado siguiente**, que el caller persiste en la misma operación de DB.

- `identify(text, contacts, stateOf)` → `IncomingMatch.NoMessage | UnknownSender | Matched(contact, message)`.
- `encrypt(contact, state, MessageContent)` → `Encrypted(wireText, nextState)`; `decrypt(contact, state, Sk1Message)` → `Decrypted(content, nextState)`.
- Cada `ratchetMode` es una `RatchetStrategy` registrada (hoy solo `SymmetricRatchetStrategy`). Un contacto cuyo modo no tiene estrategia nunca matchea.
- `MessageContent` (hoy solo `Text`) + `MessageContentCodec` (v1 = UTF-8 sin marco). Los tipos nuevos (archivos) van dentro del plaintext cifrado, señalizados con una nueva `Sk1Header.version`.

### Routing tag (identificación de contacto)

- **Con ratchet**: `tag = HMAC(chain_key_receive, "routing")[:8]`. Avanza por mensaje.
- **Sin ratchet (futuro)**: `tag = HMAC(publicKey, "routing")[:8]` — estático.

### Fingerprint de contacto

Distinto de `RoutingTag`. `Fingerprint.of(publicKey)` deriva SHA-256 de la public key del contacto, truncado a 16 bytes, hex — identificador estático usado para lookup/display (`ContactEntity.fingerprint`), no para enrutamiento.

### Formato de mensaje SK1 (`core-format`)

```
SK1:<routing-tag-b64>:<header-b64>:<payload-b64>
```

- **`Sk1Header`**: binario fijo, 10 bytes (`version: Byte`, `ratchetMode: Byte`, `counter: Long` big-endian).
- **`Sk1Message`**: `routingTag` + `header` + `payload` (`nonce` de 12 bytes + ciphertext AEAD concatenados). Segmentos en Base64 URL-safe sin padding.
- `Sk1Message.parse(text)` retorna `null` ante texto no-SK1 o malformado (Base64 inválido, header con tamaño incorrecto) — nunca lanza para input no reconocido.
- `Sk1Message.build(routingTag, header, payload)` arma el string completo listo para insertar.
- **Protección contra contaminación de input**: al insertar, `commitText(mensaje)` + `commitText("\n")`; al parsear, se toma el primer fragmento no vacío del clipboard antes de `parse()`.

## 4. Modelo de seguridad: identidad, DB_KEY y niveles

### 4.1 Dos secretos, dos protecciones equivalentes

| Secreto                                | Capa 1 (Keystore)                                                          | Capa 2 (passphrase)                                 |
| -------------------------------------- | -------------------------------------------------------------------------- | --------------------------------------------------- |
| **DB_KEY** (simétrica, abre SQLCipher) | Wrapping key con `setUserAuthenticationRequired(true)` — exige biometría   | `PassphraseEnvelopeCipher` con Argon2id(passphrase) |
| **Identity private key** (X25519)      | Wrapping key **sin** auth requerida — vive dentro de la DB ya desbloqueada | `PassphraseEnvelopeCipher` con Argon2id(passphrase) |

Regla de diseño: **la biometría solo protege el DB_KEY**. La identity private key, una vez dentro de la DB, solo requiere passphrase. En LOW, la passphrase es `""` — mismo código, sin caso especial.

### 4.2 Niveles de seguridad (Low/Medium/High)

Nivel global de la app. Main App y Teclado (IME) comparten `SessionVault` y un único modelo de niveles.

| Nivel      | Passphrase de usuario | Frecuencia de re-confirmación                                                                              |
| ---------- | --------------------- | ---------------------------------------------------------------------------------------------------------- |
| **Low**    | No (`""`)             | Solo biometría, una vez por sesión                                                                         |
| **Medium** | Sí                    | Biometría de entrada una vez; passphrase se re-pide solo para operaciones que usan la identity private key |
| **High**   | Sí                    | Passphrase en cada acción crítica; DB_KEY nunca persiste entre operaciones                                 |

### 4.3 `level_app` vs `level_db`

`level_app` (DataStore, decide qué UI mostrar) y `level_db` (columna en `app_settings`, fuente de verdad). Tras cada desbloqueo exitoso se sincronizan (self-healing).

### 4.4 `SessionVault` — vault único compartido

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
- Ningún consumidor toca la DB directamente: todos pasan por `SecureDataAccess.transaction(freshKeyForHigh) { … }` (`core-session`), que llama a `withDbKey`, abre la DB, expone los repositorios de `core-domain` (`contacts`, `ratchetStates`, `identity`, `settings`) dentro del bloque y la cierra al terminar. Los flujos con DB_KEY propia fuera de la sesión (wizard, cambio de seguridad) usan `withRawKey(dbKey) { … }`. Nunca se mantiene una conexión ni repositorios como estado entre llamadas — esto es lo que permite que High funcione (ningún componente retiene la key ni la DB más allá de la operación autenticada).
- Entidades Room, DAOs y `SecureDatabase` son `internal` a `core-storage`; su única puerta pública es `RoomSecureStoreOpener`.
- `SessionComponents` (`core-session`) agrupa `SessionGuard`, `SessionVault`, `SecureDataAccess` y `MainDataController`, una instancia por proceso. El `Application` la expone vía `SessionComponentsOwner`; los módulos la obtienen con `context.sessionComponents`, sin depender del `Application` concreto.
- `isSessionActive` es `StateFlow<Boolean>` — ante invalidación, la UI simplemente reinicia el flujo de entrada desde cero.

### 4.5 `SecurityAuthBlock` — bloque de autenticación unificado

Componente compartido entre Main App e IME, cuatro modos (`SETUP_NEW`, `LOGIN`, `CHANGE_SECURITY`, `CRITICAL_ACTION`), reemplaza toda lógica de passphrase/biometría duplicada.

- El campo de passphrase actual admite un puente opcional de estado externo (`externalCurrentPassphrase` / `onExternalCurrentPassphraseChange`): si son `null` (uso normal en Main App), el componente maneja su propio estado interno y el usuario escribe con el teclado del sistema. Si vienen provistos (uso del IME), el valor y los cambios se delegan al caller — necesario porque **dentro del panel cripto no se puede abrir otro teclado sobre el propio IME**; toda pulsación física se redirige al campo activo del panel vía un `InputConnection` a medida en `KeyboardView`.
- Devuelve `AuthBlockResult.Ready(currentPassphrase, newPassphrase, authenticatedCipher, currentInnerWrapped, freshDbKey)` — el caller decide qué hacer con cada campo según su propio flujo.

### 4.6 `SessionGuard` — timers de inactividad

Basado en `AlarmManager.setAndAllowWhileIdle`. Foreground (2 min) mientras hay pantalla de sesión activa o panel crypto abierto; IME background (5 min) con IME ya autenticado, panel cerrado, mismo host activo.

### 4.7 Invalidación de sesión — triggers

| Trigger                              | Mecanismo                                                                       |
| ------------------------------------ | ------------------------------------------------------------------------------- |
| Timer de inactividad vencido         | `AlarmManager` → `SessionTimeoutReceiver` → `invalidate()`                      |
| Cambio de host (cualquier dirección) | `SessionVault.registerHost(packageName)`                                        |
| Bloqueo real de pantalla             | `BroadcastReceiver` de `Intent.ACTION_SCREEN_OFF` → `sessionVault.invalidate()` |

## 5. Panel cripto del IME (funcional)

### 5.1 Flujo general

El texto cifrado proviene de cualquier app de mensajería, sin acceso directo al input — el flujo es: **seleccionar texto → copiar → activar el teclado sobre un input activo → presionar el botón cripto**. El panel opera exclusivamente sobre el clipboard del sistema (lectura fresca, sin listener persistente, cada vez que se abre el panel — independiente del nivel de seguridad).

### 5.2 Estados del panel (post-autenticación)

- **`Loading`**: se muestra mientras corre el batch de auth + lectura de clipboard + matcheo + descifrado, en cualquier nivel de seguridad.
- **Estado A — Iniciar** (`CryptoPanelState.Init(WarningType.NO_MESSAGE)`): clipboard vacío o sin formato SK1 válido. Select de contacto habilitado, input de mensaje, botón "Cifrar y enviar". Aviso no bloqueante.
- **Estado A'' — Remitente no verificado** (`CryptoPanelState.Init(WarningType.UNKNOWN_SENDER)`): el clipboard tiene un mensaje SK1 válido en formato pero el routing tag no matchea ningún contacto local. Mismo layout que Estado A, con aviso visible.
- **Estado B — Responder** (`CryptoPanelState.Reply(contact, plaintext)`): el routing tag matchea un contacto conocido; el mensaje ya viene descifrado en el mismo batch. Muestra nombre del contacto, mensaje en solo lectura, botones "Responder" y "Salir".
  - **Salir**: limpia el clipboard, cierra el panel.
  - **Responder**: limpia el clipboard, pasa al layout de Estado A con el select de contacto preseteado/bloqueado al contacto detectado.

### 5.3 Matching de remitente

Lo hace `MessageEngine.identify` (`core-messaging`, ver sección 3): toma la primera línea no vacía del clipboard, intenta `Sk1Message.parse()` y prueba el routing tag esperado de cada contacto (derivado por su `RatchetStrategy`; para symmetric, de `chainKeyReceive`) contra el tag del mensaje. Sin Android ni DB.

### 5.4 `CryptoPanelController` — batch orquestador

Orquestador fino: clipboard → `SecureDataAccess.transaction` → `MessageEngine` → `TextInserter`. No contiene lógica criptográfica ni acceso directo a la DB.

```kotlin
class CryptoPanelController(
    dataAccess: SecureDataAccess,
    clipboard: ClipboardAccess,
    textInserter: TextInserter,
    engine: MessageEngine = MessageEngine()
) {
    suspend fun inspectClipboard(freshDbKeyForHigh: ByteArray? = null): CryptoPanelState
    suspend fun onEncryptAndSend(contactId: Long, plaintext: String, freshDbKeyForHigh: ByteArray? = null)
    fun onReply()
    fun onExit()
}
```

- `inspectClipboard`: lee clipboard, trae todos los contactos + estados de ratchet en una sola sesión de DB, matchea, y si hay match **también descifra en la misma transacción** (avanza y persiste `chainKeyReceive`/`counterReceive`) — todo el batch de detección+descifrado ocurre en una sola apertura de DB, sin re-autenticar.
- `onEncryptAndSend`: cifra el mensaje nuevo, arma el `Sk1Message`, avanza y persiste `chainKeySend`/`counterSend`, e inserta el resultado en el input activo del host vía `TextInserter`.
- `onReply`/`onExit`: limpian el clipboard del sistema.

**Pendiente conocido**: `onEncryptAndSend` en nivel High no tiene todavía su propia re-autenticación — hoy se invoca con `freshDbKeyForHigh = null`, lo cual falla en High porque la key del login ya fue zeroizada al terminar ese flujo. Falta decidir si el envío dispara un `SecurityAuthBlock(CRITICAL_ACTION)` propio antes de cifrar.

### 5.5 Redirección de teclado dentro del panel

Mientras el panel está abierto (`showCrypto = true`), toda pulsación física y toda acción de clipboard se redirige exclusivamente a uno de dos campos, nunca al input real del host: el campo de passphrase (`CryptoPanelUiState.Idle`) o el campo de mensaje (`CryptoPanelUiState.Unlocked` con `CryptoPanelState.Init`). El estado del panel (nivel, `uiState`, passphrase, mensaje, contacto preseteado, `authInFlight`) vive en `CryptoPanelStateHolder`, propiedad del Service y no de los composables — necesario porque el `ComposeView` puede recrearse mientras el prompt biométrico está en pantalla, y el Service es quien sobrevive a ese ciclo.

`KeyboardView` no conoce el panel cripto: recibe un `KeyboardOverlay(inputTarget, content)` opcional. Mientras hay overlay, toda pulsación va a su `inputTarget`; el holder provee el suyo (campo de passphrase en `Idle`, campo de mensaje en `Unlocked(Init)`, ignorado en otro caso). Cualquier panel nuevo del IME se conecta igual. Enter no actúa como submit en ningún campo (inserta salto de línea); el envío/confirmación siempre pasa por un botón dedicado.

### 5.6 Datos de contacto disponibles al panel

`MainDataController.data` (`StateFlow<MainAppData>`) expone `contacts: List<ContactSummary>` (`id`, `name`, `ratchetMode`), poblado en el mismo batch de autenticación (`EntryController.syncLevelAndLoadMainData`) — el panel lo usa directamente para el selector de contacto en Estado A, sin volver a tocar la DB para esa lista.

## 6. Intercambio QR — flujo unificado iniciador/secundador

Dos pantallas genéricas (`CreateQrScreen` / `ScanQrScreen`) en vez de pantallas por rol — el estado "iniciador o secundador" está codificado en el tipo de payload (`QrPayload.Init` vs `QrPayload.Response`).

`PendingHandshakeEntity`/DAO fueron eliminados por completo del código. El "flujo de retomar tras interrupción" depende de que el usuario conserve/reciba el QR por otro medio — no hay recordatorio ni estado visible de "invitación en curso" en la UI (backlog).

El escaneo por cámara solicita el permiso `CAMERA` en runtime (`CameraPermissionGate`) antes de mostrar la vista previa.

`HandshakeCompletionController` es el único orquestador de la mitad DB-touching del handshake — desenvuelve la identity private key, deriva shared secret, persiste `ContactEntity`+`RatchetStateEntity`, y devuelve `MainAppData` releída en la misma transacción.

## 7. Wizard de configuración inicial

Vive únicamente en Main App. Verifica biometría disponible, permite elegir nivel de seguridad, corre `SecurityAuthBlock(SETUP_NEW)`, genera DB_KEY e identidad X25519 con doble envoltura (Keystore + passphrase), y puebla `SessionVault`/`MainAppData` en el mismo flujo.

`IdentityKeystoreWrapper.ensureFreshWrappingKey()` limpia cualquier alias de Keystore huérfano antes de generar uno nuevo — solo se invoca en el wizard, nunca en login.

## 8. Sistema de UI compartido

- **`MenuScreen`**: shell único para pantallas y subpantallas — título grande centrado (raíz) o pequeño con flecha atrás (subpantalla), lista de `blocks` con espaciado fijo, scrollable, limpieza garantizada vía `onDispose`.
- **`SecurityAuthBlock`**: ver sección 4.5.
- **`PassphraseField`**: input reusable con máscara y toggle de visibilidad.
- **`MainDestination` + `BottomNavBar`** (`core-ui/navigation`): cada feature expone su destino (id, label, ícono, contenido) y `MainActivity` arma la lista. Hoy: Contacts / Settings / About.
- **`SecureKeyboardTheme`**: fix de contraste en modo oscuro vía `Surface`, sin `fillMaxSize()` para no reclamar toda la altura disponible dentro del IME.

## 9. Estructura del proyecto (módulos Gradle)

Capas con dependencias en una sola dirección: `app → feature-* → core-session / core-ui → core-domain ← core-storage`, y `core-messaging → core-domain + core-crypto + core-format`. **Ninguna feature depende de otra.**

```
secure-keyboard/
├── build-logic/          # convention plugins: securekeyboard.android.{application,library,compose}, .jvm.library
├── gradle/libs.versions.toml   # única fuente de versiones
│
├── core-crypto/          (JVM)     X25519, HKDF, SymmetricRatchet, AeadCipher, RoutingTag, Fingerprint, RatchetInit
├── core-format/          (JVM)     Sk1Header, Sk1Message, QrPayload, Base64Codec
├── core-domain/          (JVM)     model/ (Contact, ContactSummary, RatchetState, StoredIdentity, SecurityLevel, RatchetMode)
│                                   repository/ (contratos) · data/ (SecureTransaction, SecureStoreOpener)
├── core-messaging/       (JVM)     MessageEngine, ratchet/ (RatchetStrategy, SymmetricRatchetStrategy), content/ (MessageContent)
├── core-keystore/        (Android) IdentityKeystoreWrapper, BiometricUnlock
├── core-storage/         (Android) Room + SQLCipher (internal), repositorios, RoomSecureStoreOpener,
│                                   DbKeyProvider, IdentityKeyProvider, PassphraseEnvelopeCipher · schemas/
├── core-session/         (Android) SessionComponents · vault/ (SessionVault, SessionGuard, SessionTimeoutReceiver)
│                                   auth/ (EntryController, SecurityLevelStore, BiometricGate*, PassphraseValidator)
│                                   data/ (SecureDataAccess, MainDataController, MainAppData) · ui/ (SecurityAuthBlock)
├── core-ui/              (Android) theme/, components/ (MenuScreen, PassphraseField), navigation/ (MainDestination, BottomNavBar)
├── core-panic/           (JVM)     placeholder
│
├── feature-onboarding/   OnboardingWizardScreen, WizardController
├── feature-auth/         LoginScreen
├── feature-contacts/     ContactsScreen, DeleteContactScreen, contactsDestination
│                         handshake/ (HandshakeCompletionController) · handshake/create/ · handshake/scan/
├── feature-settings/     SettingsScreen, ChangeSecurityScreen, SecurityUpdateController, AboutScreen, *Destination
├── feature-ime/          service/ (SecureInputMethodService, ComposeIMEOwners)
│                         keyboard/ (KeyboardView, layout/, keys/) · cryptopanel/ (StateHolder, Host, Controller, State)
│                         clipboard/ · input/ (TextInserter)
│
└── app/                  shell: SecureKeyboardApplication (raíz de composición), MainActivity (entrada + navegación)
                          src/debug/: CryptoTestActivity, StorageTestActivity
```

Cada módulo declara sus propios componentes y permisos en su `AndroidManifest.xml` (core-session: `BiometricGateActivity`, `SessionTimeoutReceiver`; feature-ime: el servicio IME; feature-contacts: cámara); se fusionan en `app`.

### 9.1 Cómo agregar una funcionalidad

Ejemplo: vault de información importante.

1. **Datos**: en `core-domain`, el modelo y su `VaultRepository`; exponerlo en `SecureTransaction`. En `core-storage`, la entidad + DAO (`internal`), la implementación Room y una migración de Room (el esquema actual está en `core-storage/schemas/`).
2. **Lógica pura** (si la hay): módulo JVM propio o dentro de `core-messaging` si viaja como mensaje (archivos → nuevo `MessageContent` + codec).
3. **UI**: módulo `feature-vault` que depende de `core-session` + `core-ui` + `core-domain`, accede a datos solo vía `context.sessionComponents.secureDataAccess.transaction { vault… }`, y expone `vaultDestination(...)`.
4. **Conectar**: sumar `vaultDestination(...)` a la lista de `MainActivity` e `implementation(project(":feature-vault"))` en `app`. Si debe aparecer en el teclado, el Service le pasa un `KeyboardOverlay`.

Nada de lo existente cambia salvo esos puntos de registro.

## 10. Seguridad — mecanismos y remediaciones

| Área                           | Mecanismo                                                        | Remediación / detalle                                                                                                                                                  |
| ------------------------------ | ---------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| DB_KEY                         | Keystore (biometría) + `PassphraseEnvelopeCipher` (passphrase)   | Doble capa; sin passphrase correcta, AEAD falla antes de llegar a Keystore                                                                                             |
| Identity private key           | Keystore (sin auth) + `PassphraseEnvelopeCipher` (passphrase)    | Misma doble capa que DB_KEY                                                                                                                                            |
| Storage de contactos/identidad | SQLCipher (AES)                                                  | Gateado por DB_KEY                                                                                                                                                     |
| Sesión compartida              | `SessionVault` único, timers `AlarmManager`                      | Invalidación proactiva sin servicios corriendo en background                                                                                                           |
| Mensajería                     | X25519 + ratchet simétrico + AES-GCM                             | Forward secrecy hacia atrás únicamente; nonce aleatorio por mensaje, sin dependencia de contador sincronizado                                                          |
| DB abierta transitoriamente    | `SecureDataAccess.transaction { }` (único acceso a la DB)        | Ningún componente retiene repositorios ni conexión más allá de la operación autenticada — crítico para nivel High |
| Clipboard                      | Solo ciphertext lo toca; lectura fresca sin listener persistente | El plaintext descifrado nunca pasa por el clipboard del sistema; se limpia al Salir/Responder                                                                          |
| Pantalla                       | `FLAG_SECURE`                                                    | Validado sobre el overlay del IME                                                                                                                                      |
| Backups                        | `allowBackup=false`                                              | Sin export de claves de Keystore a backups en la nube                                                                                                                  |
| Modo pánico                    | UI placeholder (botón deshabilitado)                             | Sin lógica implementada                                                                                                                                                |
| Root/instrumentación runtime   | Verificación mínima (no bloqueante)                              | Pendiente                                                                                                                                                              |
| Passphrase brute-force         | KDF lenta (Argon2id)                                             | Sin oráculo de verificación                                                                                                                                            |
| Accesibilidad (panel cripto)   | Sin soporte a `AccessibilityService` de terceros                 | Pendiente, requisito duro antes de dar el panel por completo                                                                                                           |
| Bloqueo real de pantalla       | BroadcastReceiver de `ACTION_SCREEN_OFF`                         | Invalida sesión independientemente del frontend activo                                                                                                                 |
| Permiso de cámara              | Solicitado en runtime vía `CameraPermissionGate`                 | Requerido antes de mostrar la vista previa de escaneo QR                                                                                                               |

## 11. Estado actual del proyecto

### Funcional y completo

- Sistema de sesión compartido (`SessionVault`/`SessionGuard`), con timers de inactividad, invalidación por cambio de host y por bloqueo real de pantalla.
- Fix de Keystore ante reinstalación (`ensureFreshWrappingKey()`).
- Sistema de UI compartido (`MenuScreen`, `SecurityAuthBlock`, `PassphraseField`, `BottomNavBar`), usado consistentemente en Wizard, Login, Contacts, Settings, ChangeSecurityScreen, DeleteContactScreen, y el panel cripto del IME.
- Main App: `AboutScreen`, `SettingsScreen`, `ContactsScreen`, navegación por `BottomNavBar`.
- Flujo de contactos/QR completo, probado en los 3 niveles de seguridad.
- Carga de `MainAppData` integrada al flujo de autenticación.
- **Panel cripto del IME, funcional de punta a punta**:
  - Autenticación vía `SecurityAuthBlock(LOGIN)`, con el campo de passphrase redirigido al teclado propio del panel (sin poder abrir otro IME sobre sí mismo).
  - Lectura fresca del clipboard del sistema al abrir el panel, en cualquier nivel de seguridad.
  - Detección de mensaje SK1 y matcheo por routing tag contra los contactos locales, sin exponer DAOs fuera de una sesión de DB abierta puntualmente.
  - Descifrado real del mensaje detectado (Estado B), con avance y persistencia del ratchet de recepción, en el mismo batch que la detección.
  - Cifrado y envío de mensaje nuevo o de respuesta (Estado A / A''), con avance y persistencia del ratchet de envío, insertado directamente en el input activo del host.
  - Estado de carga (`Loading`) visible mientras corre el batch completo.
  - Selector de contacto implementado como lista inline (sin `DropdownMenu`, que generaba conflictos de ventana/foco dentro del IME).
  - Limpieza de clipboard al salir o al pasar a responder.

### Pendiente

1. **Nivel High para envío de mensajes**: `onEncryptAndSend` no tiene todavía su propia re-autenticación; hoy solo funciona con la key cacheada de Low/Medium. Falta decidir el mecanismo de re-auth puntual para cifrar bajo High.
2. **Ícono/indicador de nivel de protección (`ratchetMode`)** en los estados A/A''/B — pendiente de definir el asset o representación visual; hoy no se muestra ningún indicador, ya que solo existe un modo implementado.
3. **Estrategia de migración Room real**: no aplica todavía, proyecto sigue en desarrollo con reinstalación limpia.
4. **Accesibilidad del panel cripto**: restricción de `AccessibilityService` de terceros — requisito duro antes de dar el panel por completo.
5. **Runtime permission `WRITE_EXTERNAL_STORAGE`** para Download en API 26-28 — declarado en manifest, nunca solicitado en runtime (no bloqueante, `MediaStore` cubre API 29+).
6. **Revisión de edge cases de invalidación de sesión**: ventana flotante, comportamiento exacto al cambiar entre dos apps de mensajería con el teclado abierto en ambas.
7. **Panic mode (`core-panic`)** — placeholder puro, sin lógica.
8. **Confirmación visual/UX de `DeleteContactScreen`** — funcional, sin pulido de diseño final.
9. **Clipboard propio vs. documento**: `SystemClipboardWatcher` registra un `OnPrimaryClipChangedListener` en cada `onStartInputView` y nunca llama a `stop()`, así que el listener queda activo (y posiblemente duplicado) mientras viva el Service. Contradice "sin listener persistente del sistema" (§2) — decidir si se corrige el código o el documento.
10. **Separador al insertar**: §3 describe `commitText(mensaje)` + `commitText("\n")`, pero `onEncryptAndSend` solo inserta el mensaje.
11. **Permisos de red heredados**: ML Kit (`com.google.android.datatransport`) agrega `INTERNET` y `ACCESS_NETWORK_STATE` al manifest fusionado, en una app que se define como offline. Evaluar quitarlos con `tools:node="remove"` y verificar que el escaneo siga funcionando.

## 12. Backlog general (no bloqueante)

- Handshake asíncrono robusto — sin recordatorio ni estado visible de "invitación en curso" en la UI.
- Modos de ratchet "sin ratchet" y "ratchet completo" (Double Ratchet real).
- Modo pánico (`core-panic`).
- Rotación del par de identidad raíz.
- Minimización fina de memoria en niveles Medium/High.
- Restricción de accesibilidad en el input del panel cripto — requisito duro para versión final.
- Verificación de root (mínima, no bloqueante).
- Fork de AOSP LatinIME — evaluar solo si el producto lo justifica.
