# vaultBoard — Documentación del Proyecto

> **Etapa: Public (pre-release).** El proyecto deja de ser una PoC. Este documento describe el
> diseño objetivo de la etapa pública y marca explícitamente el estado de cada parte:
> **[implementado]**, **[pendiente]** (decidido, sin código) o **[a definir]** (requiere diseño
> y consenso antes de implementarse). La hoja de ruta está en la sección 16.

## 1. Resumen

Teclado Android nativo orientado a privacidad, que funciona como una capa de cifrado sobre cualquier aplicación de mensajería (WhatsApp, Telegram, SMS, etc.) y que a la vez sirve como teclado de uso diario. El teclado inserta texto directamente en la app activa sin depender de sus APIs. La aplicación no usa Internet: cualquier medio de mensajería actúa únicamente como transporte del ciphertext (texto) o del archivo cifrado (`.vbx`).

**Enfoque del proyecto**: privacidad del contenido, no anonimato del transporte. Se asume que el medio de mensajería ya revela quién habla con quién frente a un observador externo; el objetivo es que el contenido sea indescifrable para cualquiera excepto el destinatario.

**Reglas de diseño fundamentales**:

- **Frontends excluyentes**: los dos frontends — Main App (Activity) e IME (Service, teclado + panel cripto) — nunca comparten una sesión. Cada uno se registra como "host" ante `SessionVault`; cualquier cambio de host invalida la sesión del lado contrario (matriz completa en 4.7).
- **Cero Internet**: sin permisos de red, sin telemetría, sin crash reporting remoto. Toda verificación (incluido el IDS) es local.
- **Distribución**: repositorio open source, fuera de Google Play, pero cumpliendo sus políticas (permisos mínimos y justificados, sin `QUERY_ALL_PACKAGES`, política de privacidad), de modo que pueda publicarse en la store sin cambios mayores.

## 2. Licencia y distribución

- **Licencia**: Apache-2.0 (`LICENSE` + `NOTICE`). Exige conservar el crédito en forks y redistribuciones. **[pendiente]**
- **Código de terceros**: solo licencias compatibles con Apache-2.0, sin copyleft (se descartan GPL como HeliBoard/OpenBoard). El teclado base es FlorisBoard (Apache-2.0); su aviso de copyright se conserva en `NOTICE`.
- **Reportes de errores**: plantillas de issues en GitHub (pasos, versión, dispositivo, nivel de seguridad). No hay reportes automáticos. **[pendiente]**
- **SDK**: `minSdk = 31` (Android 12). `targetSdk`/`compileSdk` en la última versión estable, siempre que no rompa el funcionamiento en Android 12 (hoy `targetSdk 37`, `compileSdk 37.2`; edge-to-edge en Main App e IME). **[implementado]**, validado en Android 12; falta validar en Android 16/17 antes de publicar.

## 3. Features

| Feature | Estado |
| --- | --- |
| Teclado de uso diario (basado en FlorisBoard) con panel cripto integrado | [pendiente] — hoy teclado propio básico en Compose |
| Cifrado de mensajes de texto + detección y descifrado automático | [implementado] |
| Identidad criptográfica X25519, doble capa (Keystore + passphrase) | [implementado] |
| Intercambio de identidad vía QR (Crear QR / Escanear QR) | [implementado] |
| Contactos: crear vía handshake, listar, eliminar (gateado) | [implementado] |
| Verificación de fingerprint con el contacto | [pendiente] |
| Clipboard propio con historial (memoria + 4 entradas); listener solo con teclado visible | [implementado] |
| Sesión unificada (`SessionVault`) con matriz de invalidación (4.7) | parcial — falta corregir cambios de configuración y segundo plano |
| Wizard inicial (biometría, nivel, identidad, DB) | [implementado] |
| Cambio de nivel / passphrase (`SecurityUpdateController`) | [implementado] |
| Onboarding guiado para activar el teclado | [pendiente] |
| Sistema de componentes UI con descripciones de contenido | parcial — base existente (sección 13) |
| Modo pánico: borrado total desde Settings | [pendiente] — hoy botón deshabilitado |
| IDS local: detección, bloqueo y desbloqueo reforzado | [pendiente] |
| Protección post-cuántica (híbrida) | [a definir] |
| Envío de archivos cifrados (`.vbx`) | [a definir] |
| Vault cifrado de archivos y textos | [a definir] |
| Respaldo / recuperación de identidad | backlog (fuera de esta etapa) |

## 4. Arquitectura criptográfica

```
X25519 (acuerdo de clave por contacto)   [+ ML-KEM híbrido: a definir, sección 9]
↓
HKDF (deriva chain_key_0, dos chains independientes: send/receive)
↓
Ratchet simétrico (chain key → message key, por mensaje)
↓
AEAD (AES-GCM)
```

- Las claves privadas nunca se comparten ni se exportan.
- El ratchet provee forward secrecy hacia atrás. No cubre mensajes futuros (no hay DH ratchet completo) — limitación aceptada.
- `ratchetMode` por contacto determina el comportamiento. Hoy solo existe `RATCHET_MODE_SYMMETRIC`. "Sin ratchet" y "ratchet completo" quedan en backlog con el campo ya reservado.

### Primitivas implementadas (`core-crypto`)

- **`SymmetricRatchet`**: avanza la chain key un paso por mensaje vía HMAC-SHA256, derivando una message key distinta por paso (`advance()`), sin reconstrucción hacia atrás. `currentChainKey()` permite leer el estado sin avanzar.
- **`RoutingTag`**: `HMAC(chainKey, "routing")[:8 bytes]`, derivado del estado de la chain antes de `advance()`.
- **`AeadCipher`**: AES-GCM sobre la message key derivada por paso. Nonce aleatorio de 96 bits por mensaje. Falla (excepción) ante autenticación inválida, sin resultado parcial.

### Motor de mensajería (`core-messaging`)

`MessageEngine` concentra identificar remitente, cifrar y descifrar; es Kotlin puro (sin DB ni UI): recibe `Contact` + `RatchetState` ya cargados y devuelve el resultado junto con el **estado siguiente**, que el caller persiste en la misma operación de DB.

- `identify(text, contacts, stateOf)` → `IncomingMatch.NoMessage | UnknownSender | Matched(contact, message)`.
- `encrypt(contact, state, MessageContent)` → `Encrypted(wireText, nextState)`; `decrypt(contact, state, Sk1Message)` → `Decrypted(content, nextState)`.
- Cada `ratchetMode` es una `RatchetStrategy` registrada (hoy solo `SymmetricRatchetStrategy`).
- `MessageContent` (hoy solo `Text`) + `MessageContentCodec` (v1 = UTF-8 sin marco). Los tipos nuevos van dentro del plaintext cifrado, señalizados con una nueva `Sk1Header.version`.

### 4.1 Sincronización del ratchet **[pendiente — diseño a definir en fase 1]**

Problema actual (verificado): el matching prueba solo el tag del paso actual de `chainKeyReceive`, por lo que:

1. Un mensaje perdido o leído fuera de orden deja al contacto como "remitente no verificado" para siempre.
2. `inspectClipboard` persiste el avance al descifrar; si la app o el panel se cierra sin Salir/Responder, el mismo mensaje sigue en el clipboard y al reabrir ya no matchea.
3. `onEncryptAndSend` persiste el avance de `chainKeySend` aunque el texto insertado nunca se envíe, lo que deja al emisor adelantado.
4. `Sk1Header.counter` se envía pero no se usa.

Requisitos del diseño objetivo:

- **Ventana de lookahead acotada (50 pasos)**: el receptor prueba los tags de los próximos 50 pasos de su chain, usando `counter` como pista, y avanza hasta el paso que matchea. Esto también resuelve el envío no confirmado: el receptor tolera que el emisor vaya hasta 50 pasos adelantado.
- **Claves saltadas (máx. 100 por contacto)**: las message keys de los pasos intermedios se guardan en la DB cifrada, para descifrar mensajes que lleguen tarde. Se consumen al usarse; al superar el límite se descartan las más antiguas.
- **Mensaje ya leído (últimos 50 tags)**: se registran los tags ya consumidos para mostrar "mensaje ya leído" en lugar de "remitente desconocido". No se guarda el texto descifrado.
- Validación robusta de contactos, cadenas y cambios de estado: ningún fallo de sincronía debe presentarse como "contacto inexistente".

### Routing tag (identificación de contacto)

- **Con ratchet**: `tag = HMAC(chain_key_receive, "routing")[:8]`. Avanza por mensaje.
- **Sin ratchet (backlog)**: `tag = HMAC(publicKey, "routing")[:8]` — estático.

### Fingerprint de contacto

Distinto de `RoutingTag`. `Fingerprint.of(publicKey)` deriva SHA-256 de la public key del contacto, truncado a 16 bytes, hex — identificador estático para lookup/display.

**Verificación de fingerprint [pendiente, fase 2]**: pantalla en el detalle del contacto que muestra un código corto derivado de ambas claves públicas, para compararlo con el contacto por otro canal (por ejemplo, una llamada). Si el QR se intercambió en persona, la verificación es implícita. Si el QR llegó por otro medio (sección 8), la comparación detecta una sustitución (MITM). El contacto queda marcado como "verificado".

### Formato de mensaje SK1 (`core-format`)

```
SK1:<routing-tag-b64>:<header-b64>:<payload-b64>
```

- **`Sk1Header`**: binario fijo, 10 bytes (`version: Byte`, `ratchetMode: Byte`, `counter: Long` big-endian).
- **`Sk1Message`**: `routingTag` + `header` + `payload` (`nonce` de 12 bytes + ciphertext AEAD). Segmentos en Base64 URL-safe sin padding.
- `Sk1Message.parse(text)` retorna `null` ante texto no-SK1 o malformado — nunca lanza para input no reconocido.
- **Protección contra contaminación de input**: un único `commitText(mensaje)` al insertar; al parsear se toma la primera línea no vacía del clipboard.

## 5. Modelo de seguridad: identidad, DB_KEY y niveles

### 5.1 Dos secretos, dos protecciones equivalentes

| Secreto | Capa 1 (Keystore) | Capa 2 (passphrase) |
| --- | --- | --- |
| **DB_KEY** (abre SQLCipher) | Wrapping key con `setUserAuthenticationRequired(true)` — exige biometría | `PassphraseEnvelopeCipher` con Argon2id(passphrase) |
| **Identity private key** (X25519) | Wrapping key **sin** auth requerida — vive dentro de la DB ya desbloqueada | `PassphraseEnvelopeCipher` con Argon2id(passphrase) |

Regla de diseño: **la biometría solo protege el DB_KEY**. La identity private key, una vez dentro de la DB, solo requiere passphrase.

**Nivel LOW — KDF precalculado [pendiente]**: en LOW la passphrase es `""`. El flujo de desbloqueo no cambia, pero se detecta el nivel y se entrega el resultado de Argon2id(`""`, salt) **precalculado** en vez de derivarlo en cada desbloqueo. Se calcula una vez al crear o cambiar el envelope (wizard / `SecurityUpdateController`) y se guarda junto al envelope. Al pasar a Medium/High se descarta. La seguridad es equivalente, porque `""` ya es un valor público. Elimina el retardo de Argon2 en LOW.

**Ejecución del KDF [implementado]**: Argon2id (64 MB, 3 iteraciones, paralelismo 4) se ejecuta siempre fuera del hilo principal (`Dispatchers.Default`): `PassphraseEnvelopeCipher.wrap/unwrap` son `suspend` y cambian de hilo por sí mismas, así que ningún caller puede bloquear la UI. Antes corría en el hilo principal y era la causa verificada de los ANR ("la app no responde").

### 5.2 Niveles de seguridad (Low/Medium/High)

Nivel global de la app. Main App y Teclado (IME) comparten `SessionVault` y un único modelo de niveles.

| Nivel | Passphrase de usuario | Frecuencia de re-confirmación |
| --- | --- | --- |
| **Low** | No (`""`, KDF precalculado) | Solo biometría, una vez por sesión |
| **Medium** | Sí | Biometría de entrada una vez; passphrase se re-pide solo para operaciones que usan la identity private key |
| **High** | Sí | Passphrase en cada acción crítica; DB_KEY nunca persiste entre operaciones. Excepción: mientras el panel cripto está abierto, la key del login del panel se conserva (5.4) |

### 5.3 `level_app` vs `level_db`

`level_app` (DataStore, decide qué UI mostrar) y `level_db` (columna en `app_settings`, fuente de verdad). Tras cada desbloqueo exitoso se sincronizan (self-healing).

### 5.4 `SessionVault` — vault único compartido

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
- **High**: `SessionVault` nunca cachea nada; `isSessionActive` nunca queda `true`. El caller deriva la key una vez por flujo completo y la zeroiza al terminar.
- **High en el panel cripto [pendiente]**: el panel abierto se trata como un único flujo. `CryptoPanelStateHolder` conserva la key derivada en el login del panel (para descifrar y para enviar respuestas) y la zeroiza al cerrar el panel, al cambiar de host, al vencer el timer o al invalidarse la sesión.
- `adoptUnlockedDbKey` debe zeroizar cualquier key previa antes de reemplazarla. **[pendiente]** — hoy la sobrescribe sin zeroizar.
- Ningún consumidor toca la DB directamente: todos pasan por `SecureDataAccess.transaction(freshKeyForHigh) { … }` (`core-session`), que abre la DB, expone los repositorios de `core-domain` dentro del bloque y la cierra al terminar. Los flujos con DB_KEY propia fuera de la sesión (wizard, cambio de seguridad) usan `withRawKey(dbKey) { … }`. Nunca se mantiene una conexión ni repositorios como estado entre llamadas.
- Entidades Room, DAOs y `SecureDatabase` son `internal` a `core-storage`; su única puerta pública es `RoomSecureStoreOpener`.
- `SessionComponents` (`core-session`) agrupa `SessionGuard`, `SessionVault`, `SecureDataAccess` y `MainDataController`, una instancia por proceso, expuesta vía `context.sessionComponents`.
- **Estado de UI vs sesión [pendiente]**: el estado de navegación de entrada de la Main App vive en un `ViewModel` (sobrevive a cambios de configuración), y `EntryController.evaluateEntry()` respeta una sesión activa en lugar de volver siempre al login. En High, una recreación por cambio de configuración no re-autentica y conserva los datos ya mostrados.

### 5.5 `SecurityAuthBlock` — bloque de autenticación unificado

Componente compartido entre Main App e IME, cuatro modos (`SETUP_NEW`, `LOGIN`, `CHANGE_SECURITY`, `CRITICAL_ACTION`).

- El campo de passphrase admite un puente de estado externo (`externalCurrentPassphrase` / `onExternalCurrentPassphraseChange`), necesario porque las pulsaciones vienen de un teclado propio y no del IME del sistema.
- **Teclado seguro interno [pendiente]**: los campos de passphrase de la Main App tampoco abren ningún IME (ni el del sistema ni el nuestro). Usan el mismo componente de teclado interno que el panel cripto, conectado por el puente externo. Así se elimina la exposición de la passphrase a IMEs de terceros y el caso ambiguo de usar nuestro IME dentro de nuestra propia app (mismo paquete).
- Devuelve `AuthBlockResult.Ready(currentPassphrase, newPassphrase, authenticatedCipher, currentInnerWrapped, freshDbKey)`.

### 5.6 Flujo de biometría **[pendiente]**

- En LOW se elimina la pantalla intermedia con el botón "Continuar": la biometría se abre directamente (posible gracias al KDF precalculado).
- En Medium/High, tras ingresar la passphrase, el botón muestra un estado de carga mientras corre Argon2 (fuera del hilo principal) y luego abre el prompt biométrico. Ninguna espera ocurre sin feedback visual.

### 5.7 `SessionGuard` — timers de inactividad

Basado en `AlarmManager.setAndAllowWhileIdle`. Foreground (2 min) mientras hay pantalla de sesión activa o panel cripto abierto; IME background (5 min) con IME ya autenticado, panel cerrado, mismo host activo.

### 5.8 Invalidación de sesión — matriz completa

| Evento | ¿Invalida? | Mecanismo / estado |
| --- | --- | --- |
| Rotación, tema, idioma, tamaño de fuente, multiventana, plegable | **No** | `ViewModel` — [pendiente]; hoy la UI vuelve al login (bug) |
| Prompt biométrico (`BiometricGateActivity`, actividad propia) | **No** | [implementado] |
| Diálogo de permiso del sistema (cámara) | **No** | Solo pausa la actividad |
| Selector de imágenes (QR desde galería), menú Compartir / SAF | **No**, si se vuelve antes del timer | Excepción marcada: antes de lanzar un flujo externo esperado se marca `expectingExternalFlow`; esa salida no invalida — [pendiente] |
| Cortina de notificaciones | **No** | |
| Main App pasa a segundo plano (Home / Recientes) | **Sí, inmediato** | `MainActivity.onStop()` con `!isChangingConfigurations` y sin flujo externo marcado — [pendiente]. No se usa `ProcessLifecycleOwner`: da falsos `ON_STOP` con `BiometricGateActivity` lanzada desde el IME |
| Timer de inactividad vencido | **Sí** | `AlarmManager` → `SessionTimeoutReceiver` |
| Cambio de host (Main ↔ IME, app A ↔ app B en el IME) | **Sí** | `SessionVault.registerHost(packageName)` |
| Bloqueo real de pantalla | **Sí** | `ACTION_SCREEN_OFF` |
| Cambio de nivel / passphrase | **Sí** | `SecurityUpdateController` |
| Detección del IDS | **Sí** | [pendiente], sección 11 |
| Modo pánico | **Sí** (y borrado total) | [pendiente], sección 12 |
| Muerte del proceso | **Sí** | Implícito (nada persiste en memoria) |

## 6. Teclado (IME)

### 6.1 Base: FlorisBoard **[pendiente — fase 3]**

El teclado de uso diario se basa en un fork de **FlorisBoard** (Apache-2.0, Kotlin/Compose, el mismo stack del proyecto), para cubrir el uso común (acentos, símbolos, mayúsculas, emojis, predicción) y que la app pueda adoptarse como teclado principal. Sobre esa base se integran solo nuestras funciones: el panel cripto y el clipboard propio.

- La integración respeta la arquitectura actual: `KeyboardOverlay(inputTarget, content)`. Mientras hay overlay, toda pulsación va a su `inputTarget` y nunca al input del host.
- **Predicción**: activa en el uso normal y **desactivada mientras el panel cripto está abierto** (ni sugerencias ni aprendizaje de lo que se escribe en el panel).
- El teclado propio actual (`feature-ime/keyboard/`) se conserva como teclado seguro interno (5.5) y se reemplaza como teclado de uso diario.
- El uso diario mantiene el IME abierto mucho tiempo: los timers (5.7) y la regla de cambio de host (5.8) siguen aplicando solo a la sesión cripto, no al uso del teclado.

### 6.2 Activación del teclado **[pendiente — fase 2]**

Android no permite habilitar ni seleccionar un IME por código. El onboarding guía al usuario:

1. Si el IME no está habilitado → explicar el paso y abrir `Settings.ACTION_INPUT_METHOD_SETTINGS`.
2. Si está habilitado pero no seleccionado → `InputMethodManager.showInputMethodPicker()`.
3. Detectar el estado al volver a la app y mostrar el progreso.

## 7. Panel cripto del IME

### 7.1 Flujo general

**Texto**: seleccionar texto → copiar → activar el teclado sobre un input activo → presionar el botón cripto. El panel lee el clipboard del sistema de forma fresca cada vez que se abre, sin listener persistente.

**Archivos**: no viajan por el IME ni por el clipboard (sección 14).

### 7.2 Estados del panel (post-autenticación)

- **`Loading`**: mientras corre el batch de auth + lectura de clipboard + matcheo + descifrado.
- **Estado A — Iniciar** (`Init(NO_MESSAGE)`): clipboard vacío o sin SK1 válido. Select de contacto, input de mensaje, botón "Cifrar y enviar".
- **Estado A'' — Remitente no verificado** (`Init(UNKNOWN_SENDER)`): SK1 válido, pero el tag no matchea ningún contacto **ni ninguna ventana de sincronización** (4.1).
- **Estado "Mensaje ya leído"** [pendiente]: el tag corresponde a un mensaje ya consumido (4.1).
- **Estado B — Responder** (`Reply(contact, plaintext)`): muestra contacto, mensaje en solo lectura, botones "Responder" y "Salir". Ambos limpian el clipboard.

### 7.3 `CryptoPanelController` — batch orquestador

Orquestador fino: clipboard → `SecureDataAccess.transaction` → `MessageEngine` → `TextInserter`. Sin lógica criptográfica ni acceso directo a la DB.

- `inspectClipboard`: lee clipboard, trae contactos + estados en una sola sesión de DB, matchea y, si hay match, descifra y persiste en la misma transacción.
- `onEncryptAndSend`: cifra, avanza y persiste `chainKeySend`/`counterSend`, e inserta vía `TextInserter`. Con el diseño de 4.1, un envío no confirmado no debe desincronizar al receptor.
- **Envío en High [pendiente]**: usa la key que el holder conserva mientras el panel está abierto (5.4). Hoy se invoca con `freshDbKeyForHigh = null` y falla en High.

### 7.4 Redirección de teclado dentro del panel

Mientras el panel está abierto, toda pulsación y acción de clipboard se redirige a uno de dos campos (passphrase o mensaje), nunca al input del host. El estado vive en `CryptoPanelStateHolder`, propiedad del Service, porque el `ComposeView` puede recrearse durante el prompt biométrico. Enter inserta salto de línea; el envío siempre pasa por un botón dedicado.

### 7.5 Datos de contacto disponibles al panel

`MainDataController.data` expone `contacts: List<ContactSummary>`, poblado en el mismo batch de autenticación.

## 8. Intercambio QR — flujo unificado iniciador/secundador

Dos pantallas genéricas (`CreateQrScreen` / `ScanQrScreen`); el rol está codificado en el payload (`QrPayload.Init` vs `QrPayload.Response`). El escaneo pide el permiso `CAMERA` en runtime (`CameraPermissionGate`).

`HandshakeCompletionController` es el único orquestador de la mitad del handshake que toca la DB.

El QR puede llegar por otro medio en lugar de escanearse en persona. En ese caso aplica la verificación de fingerprint (sección 4). El handshake asíncrono con estado visible de "invitación en curso" queda en backlog.

Con la protección post-cuántica (sección 9) el payload del QR crece notablemente; el diseño del QR debe contemplarlo.

## 9. Protección post-cuántica **[a definir — fase 5]**

Dirección acordada: esquema **híbrido** (X25519 + KEM post-cuántico, candidato ML-KEM-768 vía BouncyCastle, ya dependencia del proyecto). El secreto compartido combina ambos en el HKDF, así que la seguridad se mantiene si cualquiera de los dos se rompe.

Puntos a definir antes de implementar:

- Tamaño del payload QR: ML-KEM-768 agrega unos 1,2 KB de clave pública y 1,1 KB de ciphertext. Evaluar la densidad del QR y la división en varios códigos.
- Encaje en el handshake iniciador/secundador: el secundador encapsula y el iniciador desencapsula.
- Almacenamiento de la identidad ML-KEM con la misma doble envoltura que la identidad X25519.
- Señalización: modo de acuerdo de clave por contacto y versión de payload/header.
- Contactos existentes: requieren repetir el handshake para obtener protección PQ.
- Alcance: sin DH ratchet, la protección PQ cubre el secreto inicial. AES-256 y HMAC-SHA256 ya son resistentes con su tamaño actual.

## 10. Privacidad

Obligatoria: mientras la app o el teclado están abiertos no debe haber falencias de privacidad.

| Área | Mecanismo | Estado |
| --- | --- | --- |
| Capturas y grabación de pantalla | `FLAG_SECURE` en las ventanas de Main App y en la ventana del IME | **[pendiente]** — no existe en el código actual |
| Recientes | Sin snapshot de contenido (`FLAG_SECURE` / `setRecentsScreenshotEnabled(false)`) | [pendiente] |
| Accesibilidad de terceros | `setAccessibilityDataSensitive` (API 34+) en vistas sensibles; en API 31-33, detección de `AccessibilityService` habilitados + alerta | [pendiente] — el bloqueo total no es posible en Android |
| Overlays / tapjacking | `filterTouchesWhenObscured` en controles sensibles | [pendiente] |
| Passphrase | Teclado seguro interno, nunca un IME (5.5) | [pendiente] |
| Predicción | Desactivada con el panel cripto abierto (6.1) | [pendiente] |
| Clipboard | Solo el ciphertext lo toca; el plaintext nunca pasa por el clipboard del sistema; se limpia al Salir/Responder | [implementado] |
| Segundo plano | Invalidación inmediata al salir de la Main App (5.8) | [pendiente] |
| Red | Sin `INTERNET`/`ACCESS_NETWORK_STATE` (`tools:node="remove"` sobre ML Kit) | [implementado] |
| Backups | `allowBackup=false` (nube) + `dataExtractionRules` que excluye todo, incluida la transferencia entre dispositivos (Android 12+) | [implementado] |

## 11. IDS local **[pendiente — fase 4]**

Detección local (sin Internet, sin Play Integrity) de condiciones que comprometen la ejecución, reacción defensiva y reporte al usuario.

**Señales candidatas** (lista final a definir en la fase 4): root (binarios `su`, Magisk y paquetes conocidos declarados en `<queries>`, sin `QUERY_ALL_PACKAGES`), instrumentación (Frida/Xposed: puertos, librerías cargadas, `TracerPid`), depurador, emulador, build alterada (firma), `AccessibilityService` de terceros habilitados y overlays.

**Reacción ante detección**:

1. Se invalida la sesión y se bloquea la app.
2. Se muestra una alerta con el reporte de lo detectado.
3. El desbloqueo agrega un paso previo: escribir en un input una **palabra aleatoria** que aparece dentro del texto de la alerta (obliga a leerla, no a aceptarla mecánicamente). Después sigue el flujo normal.
4. El paso extra se pide **en cada desbloqueo mientras el riesgo persista**.
5. Settings ofrece una opción para desactivar el paso extra, visible **solo si ya hubo una detección previa**. En un dispositivo sin detecciones no puede desactivarse.

Limitación aceptada: las detecciones locales son evadibles por un atacante con control total del dispositivo. El IDS eleva el costo y alerta al usuario; no garantiza la detección.

## 12. Modo pánico **[pendiente — fase 2]**

Opción en Settings, gateada por `SecurityAuthBlock(CRITICAL_ACTION)`. Borra todo: DB (SQLCipher), alias de Keystore, DataStore (`level_app`, envelopes), vault de archivos y textos, y cachés. Invalida la sesión y devuelve la app al wizard. `core-panic` contiene la lógica.

## 13. Sistema de UI compartido

**Base existente [implementado]**:

- **`MenuScreen`**: shell único para pantallas y subpantallas, con título, descripción opcional, `blocks` con espaciado fijo, scroll y `onDispose`.
- **`SecurityAuthBlock`**: sección 5.5.
- **Campos** (`Fields.kt`): `VaultTextField` (único input de texto; muestra error o descripción debajo) y `PassphraseField` (máscara y toggle de visibilidad).
- **Validación** (`FieldValidation.kt`): el botón de acción queda siempre habilitado; al pulsarlo se validan todos los campos y cada error aparece bajo el suyo, actualizado en vivo hasta corregirlo. No se usan botones deshabilitados ni mudos para señalar datos faltantes. Las reglas viven fuera de la UI, con tests (`ContactNameValidator`, `PassphraseValidator`).
- **Acciones y estados**: `PrimaryButton` / `SecondaryButton` / `DestructiveButton`, `ErrorText` / `ErrorBlock` (siempre con salida), `LoadingBlock`, `EmptyState`, `DescriptionText`.
- **Listas y selección**: `ItemCard`, `OptionSelector`, `SecurityLevelSelector` (compartido por el wizard y el cambio de seguridad).
- **`MainDestination` + `BottomNavBar`**: Contacts / Settings / About.
- **`VaultBoardTheme`**: contraste en modo oscuro, sin `fillMaxSize()` dentro del IME.

**Pendiente [fase 2]**: las pantallas nuevas usan estos componentes e incluyen descripciones que explican su contenido y sus acciones. Falta: onboarding del IME, verificación de fingerprint, alertas del IDS y modo pánico. Con `targetSdk ≥ 35` el layout es edge-to-edge (insets).

## 14. Archivos cifrados **[a definir — fase 6]**

Transporte acordado: **archivo adjunto `.vbx`**. La Main App cifra el archivo y lo comparte vía el menú Compartir del sistema; el usuario lo adjunta en la app de mensajería. El receptor lo abre con vaultBoard (intent filter para `.vbx`) y lo descifra o lo guarda en el vault. No viaja por el IME ni por el clipboard.

A definir: formato del contenedor (encabezado, routing, chunking/AEAD por bloques para archivos grandes), tipos y tamaños máximos (límites de adjuntos de las apps de mensajería), consumo del ratchet por archivo, compresión previa y el riesgo de invalidación de sesión con el menú Compartir/SAF (5.8).

## 15. Vault **[a definir — fase 6]**

Espacio cifrado para guardar y descifrar archivos recibidos y textos.

- **Textos**: en la DB SQLCipher (nuevo repositorio en `core-domain`, entidad en `core-storage`).
- **Archivos**: cifrados en almacenamiento interno con claves por archivo envueltas por DB_KEY.
- A definir: visualización dentro de la app (exportar descifrado fuera de la app es una fuga), comportamiento en High (cada operación requiere passphrase) y relación con el modo pánico (borrado incluido).

## 16. Estructura del proyecto (módulos Gradle)

Capas con dependencias en una sola dirección: `app → feature-* → core-session / core-ui → core-domain ← core-storage`, y `core-messaging → core-domain + core-crypto + core-format`. **Ninguna feature depende de otra.**

```
vaultBoard/
├── build-logic/          # convention plugins: vaultboard.android.{application,library,compose}, .jvm.library
├── gradle/libs.versions.toml   # única fuente de versiones
│
├── core-crypto/          (JVM)     X25519, HKDF, SymmetricRatchet, AeadCipher, RoutingTag, Fingerprint, RatchetInit
├── core-format/          (JVM)     Sk1Header, Sk1Message, QrPayload, Base64Codec
├── core-domain/          (JVM)     model/ · repository/ (contratos) · data/ (SecureTransaction, SecureStoreOpener)
├── core-messaging/       (JVM)     MessageEngine, ratchet/, content/
├── core-keystore/        (Android) IdentityKeystoreWrapper, BiometricUnlock
├── core-storage/         (Android) Room + SQLCipher (internal), repositorios, RoomSecureStoreOpener,
│                                   DbKeyProvider, IdentityKeyProvider, PassphraseEnvelopeCipher · schemas/
├── core-session/         (Android) SessionComponents · vault/ · auth/ · data/ · ui/ (SecurityAuthBlock)
├── core-ui/              (Android) theme/, components/, navigation/
├── core-panic/           (JVM)     borrado total (pendiente)
│
├── feature-onboarding/   OnboardingWizardScreen, WizardController
├── feature-auth/         LoginScreen
├── feature-contacts/     ContactsScreen, DeleteContactScreen, handshake/
├── feature-settings/     SettingsScreen, ChangeSecurityScreen, SecurityUpdateController, AboutScreen
├── feature-ime/          service/ · keyboard/ · cryptopanel/ · clipboard/ · input/
│
└── app/                  shell: VaultBoardApplication, MainActivity
                          src/debug/: CryptoTestActivity, StorageTestActivity
```

Módulos previstos: fork de FlorisBoard integrado (fase 3; la forma de integración se define en esa fase), `core-ids` (fase 4), `feature-vault` + formato `.vbx` (fase 6).

Cada módulo declara sus propios componentes y permisos en su `AndroidManifest.xml`; se fusionan en `app`.

### 16.1 Cómo agregar una funcionalidad

1. **Datos**: en `core-domain`, el modelo y su repositorio; exponerlo en `SecureTransaction`. En `core-storage`, la entidad + DAO (`internal`), la implementación Room y **una migración de Room** (obligatoria desde la primera versión pública; esquema en `core-storage/schemas/`).
2. **Lógica pura**: módulo JVM propio o dentro de `core-messaging` si viaja como mensaje.
3. **UI**: módulo `feature-*` que depende de `core-session` + `core-ui` + `core-domain`, accede a datos solo vía `context.sessionComponents.secureDataAccess.transaction { … }` y expone su `MainDestination`.
4. **Conectar**: sumar el destino a `MainActivity` y la dependencia en `app`. Si debe aparecer en el teclado, el Service le pasa un `KeyboardOverlay`.

## 17. Seguridad — mecanismos

| Área | Mecanismo | Estado / detalle |
| --- | --- | --- |
| DB_KEY | Keystore (biometría) + `PassphraseEnvelopeCipher` | [implementado] |
| Identity private key | Keystore (sin auth) + `PassphraseEnvelopeCipher` | [implementado] |
| Storage | SQLCipher (AES), gateado por DB_KEY | [implementado] |
| Apertura de la DB | DB_KEY (256 bits aleatorios) como key raw de SQLCipher, sin PBKDF2 por apertura (`SqlCipherRawKey`) | [implementado]. Las DB creadas antes de este cambio no se pueden abrir: requiere reinstalación limpia |
| Estabilidad | Trabajo pesado fuera del hilo principal (`SecureDataAccess` abre la DB en `Dispatchers.IO` y serializa las operaciones); corrutinas de UI con `launchCatching` y `CoroutineExceptionHandler` en el scope del IME; StrictMode en debug (solo log) | [implementado] |
| Migraciones de esquema | Migraciones Room explícitas, sin `fallbackToDestructiveMigration` | [pendiente] — obligatorio para la versión pública |
| Sesión | `SessionVault` único + matriz de invalidación (5.8) | parcial |
| Mensajería | X25519 + ratchet simétrico + AES-GCM | [implementado]; sincronización robusta [pendiente] (4.1) |
| Post-cuántico | Híbrido X25519 + ML-KEM | [a definir] (9) |
| DB abierta transitoriamente | `SecureDataAccess.transaction { }` | [implementado] |
| KDF | Argon2id fuera del hilo principal | [implementado] (5.1); LOW precalculado [pendiente] |
| Passphrase brute-force | Argon2id, sin oráculo de verificación | [implementado] |
| Privacidad de pantalla/accesibilidad | Sección 10 | [pendiente] |
| Root / instrumentación | IDS con bloqueo y desbloqueo reforzado (11) | [pendiente] |
| Modo pánico | Borrado total (12) | [pendiente] |
| Red | Sin permisos de red | [implementado] |
| Backups | `allowBackup=false` + `dataExtractionRules` | [implementado] |
| Permiso de cámara | `CameraPermissionGate` en runtime | [implementado] |
| Almacenamiento externo | Descarga de QR vía `MediaStore` (API 29+); sin `WRITE_EXTERNAL_STORAGE` (minSdk 31) | [implementado] |

## 18. Hoja de ruta (etapa Public)

| Fase | Contenido |
| --- | --- |
| **0** | Alinear este documento con la etapa pública. **[hecho]** |
| **1. Estabilidad y auth** | Ver 18.1 |
| **2. UI y UX** | Sistema de componentes con descripciones · onboarding de activación del IME · verificación de fingerprint · modo pánico · plantillas de issues · LICENSE/NOTICE |
| **3. Teclado** | Fork de FlorisBoard + overlay cripto + predicción apagada en el panel |
| **4. Privacidad / IDS** | Sección 10 completa + IDS (sección 11) |
| **5. Post-cuántico** | Diseño y consenso (sección 9), luego implementación |
| **6. Archivos + vault** | Diseño y consenso (secciones 14 y 15), luego implementación |

Cada fase se detalla y se acuerda antes de escribir código.

### 18.1 Fase 1 — orden de implementación (acordado)

1. **Toolchain y SDK** (commit aislado) — **[hecho; validado en Android 12, falta Android 16/17]**: Gradle 9.9, AGP 9.5 y Kotlin 2.5 (plugin de compilador de Compose), `minSdk 31`, `targetSdk`/`compileSdk` a la última estable, edge-to-edge, eliminar `WRITE_EXTERNAL_STORAGE`.
2. **Estabilidad**: KDF y apertura de DB fuera del hilo principal, captura de excepciones en todas las corrutinas, StrictMode en debug, SQLCipher con key raw (reinstalación limpia).
3. **Sesión**: `ViewModel` de entrada, `evaluateEntry` respeta la sesión activa, zeroizar la key previa, invalidación en `MainActivity.onStop()` con excepción marcada para flujos externos.
4. **Auth**: KDF de LOW precalculado, biometría directa en LOW y loading en Medium/High.
5. **Teclado interno** para los campos de passphrase de la Main App.
6. **`FLAG_SECURE`** en `MainActivity`, `BiometricGateActivity` y la ventana del IME.
7. **Ratchet**: ventana de 50, claves saltadas (100), tags consumidos (50), estado "mensaje ya leído" en el panel.
8. **High en el panel**: key viva mientras el panel está abierto; envío funcional en High.
9. **Room**: congelar el esquema v1 como base pública y preparar `MigrationTestHelper`.

Verificación: tests de `MessageEngine` (perdidos, fuera de orden, relectura, envío no confirmado), StrictMode sin violaciones y pruebas en dispositivo en los 3 niveles (rotación, segundo plano, galería, pantalla apagada, cambio de host, envío en High).

### Backlog (fuera de esta etapa)

- Respaldo / recuperación de identidad y contactos.
- Handshake asíncrono con estado visible de "invitación en curso".
- Modos de ratchet "sin ratchet" y "ratchet completo" (Double Ratchet).
- Rotación del par de identidad raíz.
- Minimización fina de memoria en Medium/High.
- Revisión de edge cases de ventana flotante.
