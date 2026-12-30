# vaultBoard — Documentación del Proyecto

> **Etapa: Public (pre-release).** El proyecto deja de ser una PoC. Este documento describe el
> diseño objetivo de la etapa pública y marca explícitamente el estado de cada parte:
> **[implementado]**, **[pendiente]** (decidido, sin código) o **[a definir]** (requiere diseño
> y consenso antes de implementarse). La hoja de ruta está en la sección 18 y
> cómo retomar el desarrollo, en la 19.

## 1. Resumen

Teclado Android nativo orientado a privacidad, que funciona como una capa de cifrado sobre cualquier aplicación de mensajería (WhatsApp, Telegram, SMS, etc.) y que a la vez sirve como teclado de uso diario. El teclado inserta texto directamente en la app activa sin depender de sus APIs. La aplicación no usa Internet: cualquier medio de mensajería actúa únicamente como transporte del ciphertext (texto) o del archivo cifrado (`.vbx`).

**Enfoque del proyecto**: privacidad del contenido, no anonimato del transporte. Se asume que el medio de mensajería ya revela quién habla con quién frente a un observador externo; el objetivo es que el contenido sea indescifrable para cualquiera excepto el destinatario.

**Reglas de diseño fundamentales**:

- **Frontends excluyentes**: los dos frontends — Main App (Activity) e IME (Service, teclado + panel cripto) — nunca comparten una sesión. Cada uno se registra como "host" ante `SessionVault`; cualquier cambio de host invalida la sesión del lado contrario (matriz completa en 5.8).
- **Cero Internet**: sin permisos de red, sin telemetría, sin crash reporting remoto. Toda verificación (incluido el IDS) es local.
- **Distribución**: repositorio open source, fuera de Google Play, pero cumpliendo sus políticas (permisos mínimos y justificados, sin `QUERY_ALL_PACKAGES`, política de privacidad), de modo que pueda publicarse en la store sin cambios mayores.

## 2. Licencia y distribución

- **Licencia**: Apache-2.0 (`LICENSE` + `NOTICE`). Exige conservar el crédito en forks y redistribuciones. **[implementado]**
- **Código de terceros**: solo licencias compatibles con Apache-2.0, sin copyleft (se descartan GPL como HeliBoard/OpenBoard). El teclado base es LatinIME (AOSP/LineageOS, Apache-2.0); su aviso de copyright se conserva en `NOTICE`, junto con los de las demás librerías. Al añadir o actualizar una, revisar su licencia y `NOTICE`.
- **Alcance**: estas reglas se aplican a lo que se distribuye con la app. Las herramientas de desarrollo y test que no van en el APK pueden usar otra licencia libre (JUnit usa EPL).
- **Sin librerías cerradas ni servicios de Google**: los QR se generan y se leen con ZXing. ML Kit se retiró porque es código cerrado y arrastraba telemetría.
- **Reportes de errores**: plantilla de issues en `.github/ISSUE_TEMPLATE` (pasos, versión, dispositivo, nivel de seguridad), con aviso de no incluir datos privados. No hay reportes automáticos. **[implementado]**
- **SDK**: `minSdk = 31` (Android 12). `targetSdk`/`compileSdk` en la última versión estable, siempre que no rompa el funcionamiento en Android 12 (hoy `targetSdk 37`, `compileSdk 37.2`; edge-to-edge en Main App e IME). **[implementado]**, validado en Android 12 y 13; falta validar en Android 16/17 antes de publicar.

## 3. Features

| Feature | Estado |
| --- | --- |
| Teclado de uso diario (basado en LatinIME) con un botón que abre el panel cripto | [implementado] (6.1) |
| Ajustes del teclado independientes de los de la app | [implementado] (6.3) |
| Cifrado de mensajes de texto + detección y descifrado automático | [implementado] |
| Identidad criptográfica X25519, doble capa (Keystore + passphrase) | [implementado] |
| Intercambio de identidad vía QR (Crear QR / Escanear QR) | [implementado] |
| Contactos: crear vía handshake, listar, eliminar (gateado) | [implementado] |
| Verificación de contacto con código de seguridad | [implementado] (sección 4) |
| Tipo de encriptación por contacto (Standard / Post-quantum) y edición del nombre | [implementado] (4 y 9) |
| Panel cripto de pantalla completa, independiente del teclado | [implementado] (sección 7) |
| Sesión unificada (`SessionVault`) con matriz de invalidación (5.8) | [implementado] |
| Wizard inicial (biometría, nivel, identidad, DB) | [implementado] |
| Cambio de nivel / passphrase (`SecurityController`) | [implementado] |
| Teclado obligatorio: guía de activación y bloqueo si no es el seleccionado | [implementado] (6.2) |
| Sistema de componentes UI con descripciones de contenido | [implementado] (sección 13); las pantallas nuevas deben usarlo |
| Modo pánico: borrado total desde Settings | Descartado (sección 12) |
| IDS local: detección, alerta que se confirma con huella al desbloquear y vista Alerts | [implementado] (sección 11) |
| Protección post-cuántica (híbrida) | [implementado] (sección 9) |
| Envío y recepción de archivos cifrados (`.vltb`) | [implementado] |
| Vault cifrado de archivos y textos | [implementado] |
| Respaldo / recuperación de identidad | backlog (fuera de esta etapa) |

## 4. Arquitectura criptográfica

```
X25519 (acuerdo de clave por contacto)   [+ ML-KEM-768 en contactos Post-quantum, sección 9]
↓
HKDF con salt aleatorio por intercambio (por dirección: chain_key_0 y tag_key)
↓
Ratchet simétrico (chain key → message key, por mensaje)
↓
AEAD (AES-GCM)
```

- Las claves privadas nunca se comparten ni se exportan.
- El ratchet provee forward secrecy hacia atrás. No cubre mensajes futuros (no hay DH ratchet completo) — limitación aceptada.
- **Tipo de encriptación** (`RatchetMode`): se elige al crear la invitación y **no se puede cambiar**. Para usar otro con la misma persona se crea un contacto adicional; el anterior sigue funcionando.

| Tipo | Código | Qué hace |
| --- | --- | --- |
| Standard (por defecto) | 0 | X25519 + ratchet **simétrico**. No es doble ratchet: si copian las claves, hay que repetir el QR |
| Post-quantum | 3 | El mismo ratchet, con claves iniciales de X25519 + ML-KEM-768 (sección 9) |
| Doble ratchet | 2, reservado | Futuro (backlog): se recuperaría solo si copian las claves |

El código 1 ("sin ratchet") se descartó: era la única opción más débil y no debe reutilizarse.

### Primitivas implementadas (`core-crypto`)

- **`SymmetricRatchet`**: avanza la chain key un paso por mensaje vía HMAC-SHA256, derivando una message key distinta por paso (`advance()`), sin reconstrucción hacia atrás. `currentChainKey()` permite leer el estado sin avanzar.
- **`MessageLocator`**: identificador de mensaje. `tag = HMAC(tag_key, 0x01 || posición)[:8]`; la posición viaja enmascarada con el nonce (ver "Routing tag").
- **`AeadCipher`**: único AES-256-GCM con claves en memoria (`javax.crypto`): mensajes, archivos (`FileCipher`) y claves protegidas con passphrase. Lo que cifra Android Keystore va aparte, porque su clave nunca sale del sistema. Nonce aleatorio de 96 bits por mensaje. Autentica también el tag y la cabecera (datos asociados). Ante autenticación inválida lanza `AEADBadTagException`, sin resultado parcial.
- **`Hashes`** (SHA-256, SHA-512, HMAC) y **`secureRandomBytes`**: únicos sitios para resúmenes y bytes aleatorios del protocolo.

### Motor de mensajería (`core-messaging`)

`MessageEngine` concentra identificar remitente, cifrar y descifrar; es Kotlin puro (sin DB ni UI): recibe `Contact` + `RatchetState` ya cargados y devuelve el resultado junto con el **estado siguiente**, que el caller persiste en la misma operación de DB.

- `identify(text, contacts, sessionsOf)` → `NoMessage | UnsupportedVersion | UnknownSender | Own(contact) | AlreadyRead(contact) | OutOfSync(contact) | Readable(contact, message, position, state)`. Busca mensajes en cualquier parte del texto; si hay varios, prefiere el primero legible.
- `encrypt(contact, state, MessageContent)` → `Encrypted(wireText, nextState)`; `decrypt(Readable)` → `Decrypted(content, nextState)`.
- `canSend(contact, state)`: false si se respondió a una invitación Post-quantum y aún no ha llegado nada (sección 8). `encrypt` lo exige, para textos y archivos.
- Cada `ratchetMode` es una `RatchetStrategy` registrada. Los dos tipos actuales usan `SymmetricRatchetStrategy`.
- `MessageContent` (hoy solo `Text`) + `MessageContentCodec` (v1 = UTF-8 sin marco). Los tipos nuevos van dentro del plaintext cifrado, señalizados con una nueva `Sk1Header.version`.

### 4.1 Sincronización del ratchet **[implementado]**

Identificar un mensaje es independiente de la cadena; solo descifrarlo la avanza (`SymmetricRatchetStrategy`).

- **Saltos de hasta 1.000 mensajes** (perdidos o cifrados sin enviar). Más allá, el panel lo muestra como "fuera de sincronía" con el nombre del contacto; se arregla repitiendo el intercambio de QR.
- **Claves saltadas**: hasta 100 por contacto (`skipped_keys`), para mensajes que lleguen tarde. Se borran al usarse; al superar el límite se descartan las más antiguas.
- **Mensaje ya leído**: posición anterior a la esperada y sin clave guardada. No se guarda el texto descifrado.
- **Mensaje propio**: se reconoce con el tag de envío y se muestra a quién se escribió. No se puede releer: exigiría guardar sus claves.
- El estado solo se persiste si el descifrado autentica. `SecureDataAccess.transaction` es una transacción real de DB: se guarda todo o nada.

#### Renovar sin cortar la conversación (`ContactSessions`)

Al repetir el intercambio con un contacto se conserva la sesión anterior hasta que llega un mensaje con la nueva; entonces se borra. Mientras, se lee con las dos. Así una invitación falsa, o una respuesta que nadie escaneó, no cambia nada.

- **Escribe con la más nueva confirmada**: quien invitó, con la nueva (el sello ya la demuestra); quien respondió, con la anterior hasta recibir el primer mensaje.
- **Como mucho dos**: al renovar otra vez se conserva la confirmada y se descarta la que no llegó a usarse.
- **Límites**: las claves anteriores viven un poco más. Si se renueva porque la anterior estaba fuera de sincronía, quien invitó debe escribir primero; las pantallas lo explican. Antes del primer mensaje de un contacto nuevo no hay nada confirmado que conservar.

### Routing tag (identificación de contacto)

- **Con ratchet**: `tag = HMAC(tag_key, 0x01 || posición)[:8]`, con una `tag_key` por contacto y dirección, fija durante la sesión. Cambia en cada mensaje y permite reconocer cualquier posición, en cualquier orden, sin ventana de búsqueda.
- **Posición oculta**: `counter = posición XOR HMAC(tag_key, 0x02 || nonce)[:8]`. Un observador no ve el orden ni la cantidad de mensajes.
- **Límite aceptado**: quien extraiga la DB ya descifrada obtiene la `tag_key` y puede saber qué mensajes antiguos eran de cada contacto, aunque no leerlos.

### Fingerprint de contacto

Distinto de `MessageLocator`. `Fingerprint.of(publicKey)` deriva SHA-256 de la public key del contacto, truncado a 16 bytes, hex — identificador estático para lookup/display.

### Verificación de contacto **[implementado]**

Detecta que alguien haya **sustituido los QR** durante un intercambio a distancia. Leer un QR no sirve de nada (solo lleva claves públicas), pero quien controle el chat puede cambiarlos por los suyos y leer y reenviar cada mensaje sin que se note.

- **Código** (`SafetyNumber`): 60 dígitos en 12 grupos de 5, derivados con SHA-512 de una etiqueta de versión y las dos claves públicas ordenadas. Sale igual en ambos teléfonos; si hubo sustitución, cada uno ve uno distinto. No es secreto. Con 40 dígitos, buscar dos claves falsas con el mismo código costaba unas 2^66 operaciones; con 60, unas 2^99.
- **Cómo compararlo**: en una llamada, reconociendo a la persona, o en persona. **Nunca por el mismo chat**: quien cambió el QR también puede cambiar el número. El canal no tiene que ser secreto, solo difícil de suplantar.
- **Igual para los dos tipos**: solo cubre las identidades X25519. Lo demás que llevan los códigos, incluida la parte ML-KEM, lo protege el sello de la respuesta (sección 8).
- **Pantalla** (`VerifyContactScreen`): se abre desde los datos del contacto (`ContactDetailsScreen`), tras `CRITICAL_ACTION`. "Coincide" lo marca como verificado; "No coincide" lo deja sin verificar y propone eliminarlo y repetir el intercambio. La marca se puede quitar. Cada persona confirma en su teléfono.
- **Siempre explícita**: escanear con la cámara no verifica, porque la app no distingue el teléfono de la persona de otra pantalla.
- **Una vez por contacto**: renovar la sesión conserva la clave pública y, por tanto, la verificación. Si la persona reinstala, tiene otra clave y aparece como contacto nuevo sin verificar.
- **Avisos**: en la lista, en el panel cripto, al elegir el contacto y al leer un mensaje suyo, y en el vault, donde también se señala lo que envió un contacto ya eliminado. Nunca impiden enviar ni abrir.
- **Límites**: no protege si imitan la voz de forma convincente, si el teléfono está comprometido o si se pulsa "Coincide" sin comparar.

### Formato de mensaje SK1 (`core-format`)

```
SK1:<routing-tag-b64>:<header-b64>:<payload-b64>
```

- **`Sk1Header`**: binario fijo, 10 bytes (`version: Byte`, `ratchetMode: Byte`, `counter: Long` big-endian, enmascarado). Versión 2 para mensajes y 3 para el sobre de un archivo (14). Otra versión se informa como tal, no como desconocido.
- **`Sk1Message`**: `routingTag` + `header` + `payload` (`nonce` de 12 bytes + ciphertext AEAD). Segmentos en Base64 URL-safe sin padding.
- `Sk1Message.parse(text)` retorna `null` ante texto no-SK1 o malformado — nunca lanza para input no reconocido.
- **Protección contra contaminación de input**: un único `commitText(mensaje)` al insertar; `Sk1Message.findAll` localiza los mensajes aunque el chat copie fecha, nombre o texto alrededor.

## 5. Modelo de seguridad: identidad, DB_KEY y niveles

### 5.1 Dos secretos, dos protecciones equivalentes

| Secreto | Capa 1 (Keystore) | Capa 2 (passphrase) |
| --- | --- | --- |
| **DB_KEY** (abre SQLCipher) | Wrapping key con `setUserAuthenticationRequired(true)` — exige biometría | `PassphraseEnvelopeCipher` con Argon2id(passphrase) y la clave del teléfono |
| **Identity private key** (X25519) | Wrapping key **sin** auth requerida — vive dentro de la DB ya desbloqueada | `PassphraseEnvelopeCipher` con Argon2id(passphrase) y la clave del teléfono |

Regla de diseño: **la biometría solo protege el DB_KEY**. La identity private key, una vez dentro de la DB, solo requiere passphrase. En la DB está únicamente su sobre de passphrase: la capa de Keystore no exige autenticación, así que nunca se guarda suelta. Por eso cambiar el nivel o la passphrase abre el sobre con la passphrase actual.

**Claves temporales de las invitaciones**: van en la DB cifrada sin capa de passphrase. Duran lo que la invitación y no bastan sin una de las dos claves privadas de identidad (sección 8).

**La passphrase solo se puede probar en el teléfono [implementado]** (`DeviceSecret`): en Medium y High, la clave de los dos sobres es `HMAC_Keystore(Argon2id(passphrase, salt))`. La clave HMAC no se puede extraer, así que copiar los datos de la app no permite probar passphrases en otro equipo. Se crea la primera vez que se protege algo con passphrase y nunca se reemplaza; no pide huella, porque se usa antes. Low no la usa. Con root se puede seguir probando, pero solo en el teléfono y al ritmo de Argon2id. Los sobres de Medium/High hechos antes de este cambio no se abren: hay que reinstalar.

**Nivel LOW — KDF precalculado [implementado]**: en LOW la passphrase es `""`. El resultado de Argon2id(`""`, salt) se calcula una vez al crear o cambiar el envelope (wizard / `SecurityController`) y se guarda junto al envelope de DB_KEY (`emptyPassphraseKey`), así que desbloquear no ejecuta Argon2. Al pasar a Medium/High se descarta. La seguridad es equivalente, porque `""` ya es un valor público. Un envelope LOW anterior se completa solo en su primer desbloqueo. El envelope de la identity key no lo guarda: solo se abre al agregar un contacto, que ya muestra un estado de carga.

**Ejecución del KDF [implementado]**: Argon2id (64 MB, 3 iteraciones, paralelismo 4) se ejecuta siempre fuera del hilo principal (`Dispatchers.Default`): `PassphraseEnvelopeCipher.wrap/unwrap` son `suspend` y cambian de hilo por sí mismas, así que ningún caller puede bloquear la UI. Antes corría en el hilo principal y era la causa verificada de los ANR ("la app no responde").

**Cambio de passphrase a prueba de cortes [implementado]** (`SecurityUpdate`): el sobre de DB_KEY está en DataStore y el de la clave propia, en la DB, así que no se pueden escribir a la vez. Una sola escritura en DataStore decide el cambio: nivel, sobre de DB_KEY y copia del nuevo sobre de la clave propia. Si se corta antes, no cambia nada; si se corta después, el siguiente desbloqueo completa la DB y borra la copia. Mientras existe, esa copia tiene las mismas dos capas que en la DB.

### 5.2 Niveles de seguridad (Low/Medium/High)

Nivel global de la app. Main App y Teclado (IME) comparten `SessionVault` y un único modelo de niveles.

| Nivel | Passphrase de usuario | Frecuencia de re-confirmación |
| --- | --- | --- |
| **Low** | No (`""`, KDF precalculado) | Solo biometría, una vez por sesión |
| **Medium** | Sí | Passphrase + biometría al entrar; en acciones críticas, biometría, y además passphrase si la acción usa la clave privada propia |
| **High** | Sí | Passphrase en cada acción crítica; DB_KEY nunca persiste entre operaciones. Excepción: mientras el panel cripto está abierto, la key del login del panel se conserva (5.4) |

**Qué pide cada acción.** Un solo flujo, siempre en este orden: passphrase, si toca → biometría → acción. El nivel solo decide si se pide la passphrase (`asksCurrentPassphrase`, en `SecurityAuthBlock`). "Huella" admite también el PIN del teléfono.

| Acción | Low | Medium | High |
| --- | --- | --- | --- |
| Entrar en la Main App o en el panel | Huella | Passphrase + huella | Passphrase + huella |
| Volver al panel desde la misma app, dentro de su tiempo (5.7) | Nada | Nada | Passphrase + huella |
| Leer, cifrar, adjuntar o guardar dentro del panel | Nada | Nada | Nada |
| Entrar en Vault | Nada | Nada | Passphrase + huella |
| Crear QR; renombrar, verificar o eliminar contacto; exportar o borrar en Vault; cambiar tiempos; ver o cancelar una invitación | Huella | Huella | Passphrase + huella |
| Usa la clave privada: leer QR | Huella | Passphrase + huella | Passphrase + huella |
| Cambiar nivel o passphrase | Huella | Passphrase + huella | Passphrase + huella |

### 5.3 `level_app` vs `level_db`

`level_app` (DataStore, decide qué UI mostrar) y `level_db` (columna en `app_settings`, fuente de verdad). Tras cada desbloqueo exitoso se sincronizan (self-healing).

### 5.4 `SessionVault` — vault único compartido

Único punto que retiene o descarta DB_KEY e identity key, instanciado a nivel `Application`, compartido entre Main App e IME.

```kotlin
class SessionVault(private val guard: SessionGuard) {
    val isSessionActive: StateFlow<Boolean>
    fun registerHost(packageName: String): Boolean
    val lockCount: Int
    fun adoptUnlockedDbKey(rawDbKey: ByteArray, startedAt: Int): Boolean
    suspend fun <T> withDbKey(freshKeyForHighLevel: ByteArray? = null, block: suspend (ByteArray) -> T): T
    fun invalidate(reason: LockReason)
}
```

- **Low/Medium**: `withDbKey(null)` reutiliza la key cacheada.
- **High**: `SessionVault` nunca cachea nada; `isSessionActive` nunca queda `true`. El caller deriva la key una vez por flujo completo. Las pantallas y el panel la guardan solo en `HighKey` (`rememberHighKey`), que la borra al salir y al invalidarse la sesión, también en segundo plano.
- **High en el panel cripto [implementado]**: el panel abierto se trata como un único flujo. `CryptoPanelViewModel` conserva la key derivada en el login del panel (para descifrar y para enviar respuestas) y la zeroiza al cerrarse. Como en High `isSessionActive` nunca cambia, `SessionVault.invalidations` emite un aviso en cada `invalidate()` y el panel se cierra al recibirlo, salvo si se agotó el tiempo del selector (5.8).
- `adoptUnlockedDbKey` zeroiza la key previa antes de reemplazarla **[implementado]**, y siempre deja un límite de tiempo puesto.
- **Login interrumpido por un bloqueo [implementado]**: `lockCount` cambia en cada `invalidate()` y se anota al pedir la biometría. Si al terminar es otro, la key se borra y hay que volver a autenticarse, en los tres niveles.
- Ningún consumidor toca la DB directamente: todos pasan por `SecureDataAccess.transaction(freshKeyForHigh) { … }` (`core-session`), que abre la DB, expone los repositorios de `core-domain` dentro del bloque y la cierra al terminar. Los flujos con DB_KEY propia fuera de la sesión (wizard, cambio de seguridad) usan `withRawKey(dbKey) { … }`. Nunca se mantiene una conexión ni repositorios como estado entre llamadas.
- Entidades Room, DAOs y `SecureDatabase` son `internal` a `core-storage`; su única puerta pública es `RoomSecureStoreOpener`.
- `SessionComponents` (`core-session`) agrupa `SessionGuard`, `SessionVault`, `SecureDataAccess` y `MainDataController`, una instancia por proceso, expuesta vía `context.sessionComponents`.
- **Estado de UI vs sesión [implementado]**: los cambios de configuración no recrean la actividad (5.8). Si aun así se recrea, la entrada respeta una sesión activa en Low/Medium; en High vuelve a autenticar.

### 5.5 `SecurityAuthBlock` — bloque de autenticación unificado

Componente compartido entre Main App e IME, cuatro modos (`SETUP_NEW`, `LOGIN`, `CHANGE_SECURITY`, `CRITICAL_ACTION`).

- Los campos son inputs nativos. En `CHANGE_SECURITY`, la pantalla decide si se pide una passphrase nueva (`SecurityChange`): sin marcar la casilla se conserva la actual.
- **Ningún teclado de terceros recibe una passphrase [implementado]**: la Main App y el panel solo muestran su contenido si vaultBoard es el teclado seleccionado (6.2). Sustituye a la idea de un teclado interno aparte.
- Antes de pedir nada comprueba el dispositivo (`RiskGate`, sección 11). Va dentro del bloque para que ninguna pantalla pueda olvidarlo.
- **Ninguna pantalla pide la passphrase por su cuenta.** Si la acción abre la clave privada, pasa `usesPrivateKey = true`: el bloque la pide y la comprueba antes de la biometría.
- **Intentos de passphrase [implementado]** (`PassphraseAttempts`): 3 libres y después esperas de 30 s, 1, 5 y 15 min; nunca se borran datos. Se cuenta antes de comprobar, en `EntryController.resolveInnerWrapped`, y una correcta lo pone a cero. La espera se mide con el tiempo desde el encendido, no con la hora ni con ajustes que se puedan cambiar por adb (como `BOOT_COUNT`), y empieza de nuevo al reiniciar. Si se reinicia poco después de fallar puede alargarse, hasta 30 min en total. El formulario muestra cuántas fueron incorrectas, para que el dueño sepa que alguien probó.
- Devuelve `AuthBlockResult.Ready(currentPassphrase, newPassphrase, authenticatedCipher, currentInnerWrapped, freshDbKey, lockCount)`.

**`ConfirmAction`** (`core-session/ui`) es el único recorrido de lo que se confirma antes de hacerse (borrar y exportar en el vault, eliminar un contacto, silenciar una alerta): aviso → botón → `CRITICAL_ACTION` → acción.

### 5.6 Flujo de biometría **[implementado]**

- En LOW no hay pantalla intermedia: la biometría se abre directamente al entrar en la Main App o el panel. Si se cancela, queda un botón para reintentar; no se vuelve a abrir sola. Tras apagar la pantalla, espera a que el usuario vuelva.
- En Medium/High, tras ingresar la passphrase, el formulario muestra un estado de carga mientras corre Argon2 (fuera del hilo principal) y luego abre el prompt biométrico. Ninguna espera ocurre sin feedback visual.

### 5.7 `SessionGuard` — timers de inactividad

`SessionGuard` guarda la hora límite y la compara con el reloj en cada uso y antes de renovarla: una sesión vencida nunca se renueva. El aviso lo da `SessionAlarm` por dos vías: un temporizador del proceso, puntual con el teléfono despierto, y `AlarmManager.setAndAllowWhileIdle`, que puede llegar minutos tarde, por si se suspende.

Al ocultarse el teclado, el plazo pasa al de la sesión del teclado solo si la sesión es de esa app (`SessionVault.isHost`).

Los tiempos están solo en `LockTimes` y se cambian en Settings → Lock times, con autenticación. Son listas cerradas, sin "nunca". Se guardan sin cifrar; un valor no válido usa el inicial.

| Tiempo | Opciones | Inicial |
| --- | --- | --- |
| Inactividad, con la Main App o el panel abiertos | 1, 2, 5, 10 min | 2 min |
| Sesión del teclado con el panel cerrado, en la misma app (Low y Medium) | 1, 2, 5, 10 min | 5 min |
| Selector de archivos (5.8) | 30 s, 1, 2, 3 min | 1 min |

No se suman: durante una `LockException` cuenta solo su límite, y la inactividad empieza de cero al volver.

### 5.8 Invalidación de sesión — matriz completa

| Evento | ¿Invalida? | Mecanismo / estado |
| --- | --- | --- |
| Rotación, tema, idioma, tamaño de fuente, multiventana, plegable | **No** | `android:configChanges`: la actividad no se recrea y Compose se redibuja — [implementado] |
| Aviso de biometría | **No**, durante 1 minuto como máximo | `LockException.BIOMETRICS` |
| Diálogo de permiso del sistema (cámara) | **No** | Solo pausa la actividad |
| Selector de archivos (QR, adjuntar, Open file) | **No**, durante su tiempo (5.7) | `LockException.PICKER` |
| Inicio, Recientes, apagar la pantalla o escribir en otra app durante cualquiera de los dos anteriores | **Sí, inmediato** | `LockException.revoke`; cierra también el selector |
| Compartir un QR | **Sí**, al abrirse la app elegida | Salida normal, sin excepción: ningún paso posterior necesita que la app siga abierta — [implementado] |
| Cortina de notificaciones | **No** | |
| Main App o panel cripto pasan a segundo plano (Home / Recientes / Atrás) | **Sí, inmediato** | `installSecureScreen` (`onStop`) — [implementado]. No se usa `ProcessLifecycleOwner`: da falsos `ON_STOP` con `BiometricGateActivity` |
| Timer de inactividad vencido | **Sí** | `SessionGuard.expireIfDue`, desde `SessionAlarm`, `SessionTimeoutReceiver` o cualquier uso (5.7) |
| Cambio de host (Main ↔ IME, app A ↔ app B en el IME) | **Sí** | `SessionVault.registerHost(packageName)` |
| Bloqueo real de pantalla | **Sí** | `ACTION_SCREEN_OFF` |
| Cambio de nivel / passphrase | **Sí** | `SecurityController` |
| Alerta del IDS que el usuario no ha visto, al abrir el panel o en una acción crítica | **Sí** | `RiskMonitor.hasUnseenAlerts()`, sección 11 — [implementado]. En el panel no lo cierra: pide el desbloqueo ahí mismo |
| Muerte del proceso | **Sí** | Implícito (nada persiste en memoria) |

**Regla única** (`core-session/lifecycle/SecureScreen.kt`): toda actividad con datos sensibles hereda de `SecureActivity`, que aplica `installSecureScreen`, y declara `configChanges` y `launchMode="singleTask"`: nunca hay dos copias, que tendrían cada una su login (lo comprueba `ArchitectureTest`). La Main App invalida la sesión y vuelve al login; el panel se cierra (en Low/Medium, al cerrarse el panel la sesión del teclado conserva su propio plazo, 5.7). Las pantallas reaccionan con `OnSessionInvalidated`, que funciona en los tres niveles, porque en High `isSessionActive` nunca cambia.

**Limpieza de memoria al cerrar la sesión [implementado]**:

- **Claves**: se sobrescriben con ceros (`SessionVault`, `HighKey`).
- **Nombres de contactos e invitaciones** (`MainDataController`): se borran dentro de `SessionVault.invalidate` y, en High, al cerrar el panel. Una operación que termine tras el bloqueo no los vuelve a cargar.
- **Lo que hay en pantalla** (Vault, PDF, passphrase a medio escribir): en segundo plano Compose no redibuja y lo conservaría. `installSecureScreen` se lo permite un momento tras cada bloqueo y la dibuja una vez sin mostrarla, así que la pantalla se descarta entera, también las que se añadan. Una exportación en curso se cancela sin dejar copia.
- **Teclado**: al ocultarse, al cambiar de campo o al bloquearse vaultBoard, sobrescribe el texto que recordaba (`LatinIME.forgetTypedText`). El que ya había en un campo de otra app se descarta al recibirlo.
- **Límites**: los `String` y las imágenes no se pueden sobrescribir; se sueltan y Android libera esa memoria cuando le toca. No se reinicia el proceso, porque también es el del teclado. El texto cifrado pendiente de insertar se conserva. Con una herramienta de accesibilidad activa, Compose puede retener alguna copia hasta que se vuelve a abrir la app.

**Excepciones: solo `LockException`** (`core-session/lifecycle`). Toda pantalla protegida se bloquea al salir; esta es la única forma de evitarlo, con dos motivos y siempre con límite. No se añade otra sin acordarlo.

- **Compilador**: es `internal`. Las features solo pueden usar `PickFileButton` y `SecurityAuthBlock`.
- **`ArchitectureTest`** falla si se abre otra app esperando un resultado fuera de `SecureActivity`, si otro código usa `LockException` o si una actividad no hereda de `SecureActivity`.
- **Bloquear cierra también el selector**: `SecureActivity` lo abre con un código propio y lo cierra con `finishActivity` antes de bloquear, por cualquier motivo. No se avisa con un `Toast`: Android lo descarta mientras el selector se cierra y la huella lo tapa.
- **Motivo del bloqueo**: cada `invalidate(LockReason)` dice por qué, y `SecurityAuthBlock` lo muestra en el desbloqueo de siempre. Con un motivo, la biometría no se abre sola en Low: hay que pulsar Continue. Al abrir la app por primera vez no hay motivo y se abre directamente. En el panel solo se ve al agotarse el tiempo del selector: olvida el mensaje y pide el desbloqueo ahí mismo; los demás bloqueos lo cierran.
- **Un resultado tardío se descarta**: cada salida tiene su propio identificador.
- **Selector único**: `PickFileButton` abre siempre el de Android (`ACTION_OPEN_DOCUMENT`), no la galería ni otras apps. Al saber cuál es, escribir en cualquier otra bloquea.
- **Límite conocido**: Inicio y Recientes se detectan con `ACTION_CLOSE_SYSTEM_DIALOGS`, que Android no garantiza en todos los fabricantes. Si faltara, queda el tiempo máximo. Comprobado con gestos en Android 13 (MIUI).

### 5.9 Esquema de la DB y migraciones **[implementado]**

- El esquema actual es **v10** (v3 fue el primero congelado; v4 agrega `contacts.verified`; v5, `contacts.kemKeyHash` y `ratchet_states.answeredKemCiphertext`; v6, la tabla `vault_items`; v7 quita de `identity` la copia de las claves privadas sin capa de passphrase; v8, la tabla `invitations` y la respuesta completa en `ratchet_states`, y quita la clave ML-KEM fija y `contacts.kemKeyHash`; v9 quita de `app_settings` la duración general de las invitaciones, que solo existió en v8; v10 permite dos sesiones por contacto: `ratchet_states` tiene su propio `id` y `skipped_keys` depende de él). Los esquemas viven en `core-storage/schemas/` y uno publicado no se modifica: `SchemaFreezeTest` falla si cambia.
- Todo cambio de tablas sube `SecureDatabase.VERSION`, agrega su migración a `ALL_MIGRATIONS` y registra el esquema nuevo. Las migraciones conservan los datos del usuario; no se usa borrado automático.
- `MigrationTest` (en dispositivo, con SQLCipher) lleva cada versión anterior a la actual y comprueba el esquema, la identidad y el nivel. Cada migración nueva agrega su propio caso.
- Excepción anterior a la publicación: 1→2 elimina los contactos.
- **Borrado sin restos**: `PRAGMA secure_delete` en cada conexión; lo borrado se sobrescribe. `application_id` marca que ya se compactó (`VACUUM`) una vez para limpiar los borrados anteriores a esto; las migraciones a v7 y v8 lo piden otra vez.

## 6. Teclado (IME)

### 6.1 Base: LatinIME **[implementado]**

El teclado es **LatinIME**, el de Android (AOSP), en la versión que mantiene LineageOS. Vive en el módulo `keyboard-latin`; el origen, el commit y cada cambio están en `keyboard-latin/UPSTREAM.md`. Se descartó FlorisBoard porque no tiene predicción de palabras.

- `SecureInputMethodService` (`feature-ime`) hereda de `LatinIME` y añade solo lo de vaultBoard: host, timers, capturas, botones e inserción. **Su nombre no debe cambiar**: Android lo guarda como teclado activado.
- **Franja de sugerencias**: el candado abre el panel cripto (7.1) y ocupa el lugar del micrófono. "Paste encrypted message" sale a su lado cuando hay un mensaje pendiente para esa app.
- **Predicción**: se activa o desactiva en los ajustes del teclado. En las pantallas de vaultBoard no hay nunca sugerencias, corrección ni aprendizaje; se decide por paquete (`InputAttributes.isHostApp`), no por lo que declare cada campo.
- **Aprendizaje**: apagado por defecto. Si se activa, se guarda en el almacenamiento privado de la app sin nuestro cifrado, y al apagarlo se borra.
- **Clipboard**: sin historial; solo se sugiere lo último copiado.
- **Sin salidas a otros servicios**: no hay sugerencias de autocompletado (mostraban el gestor de contraseñas de Google), ni dictado por voz (dependía de otra app), ni paso a otros teclados. Mantener pulsado el espacio cambia de idioma. El selector de teclados de la barra de navegación es de Android y no se puede quitar.
- El uso diario mantiene el IME abierto mucho tiempo: los timers (5.7) y la regla de cambio de host (5.8) siguen aplicando solo a la sesión cripto, no al uso del teclado.

### 6.2 Teclado obligatorio **[implementado]**

`KeyboardGate` (`core-session/keyboard`) envuelve la Main App completa y el panel cripto: si vaultBoard no es el teclado seleccionado, solo se ve la guía para activarlo. Es, por tanto, el primer paso del wizard, antes de crear la primera passphrase.

Android no permite habilitar ni seleccionar un IME por código. La guía:

1. Si el IME no está habilitado → abre `Settings.ACTION_INPUT_METHOD_SETTINGS`.
2. Si está habilitado pero no seleccionado → `InputMethodManager.showInputMethodPicker()`.
3. Detecta el estado en vivo. Si se cambia de teclado con la app abierta, el contenido se retira y los campos se pierden.

Límites: no protege frente a servicios de accesibilidad ni a un dispositivo con root (sección 11). Algunos fabricantes sustituyen el teclado en campos de contraseña; hay que comprobarlo por dispositivo.

### 6.3 Ajustes del teclado y ajustes de vaultBoard **[implementado]**

| | Teclado | vaultBoard |
| --- | --- | --- |
| Se abren desde | El engranaje junto a la barra espaciadora | La Main App |
| Autenticación | No | Sí |
| Contienen | Idiomas, tema, teclas, sonido, vibración, corrección, sugerencias, aprendizaje, diccionario personal | Nivel, passphrase, biometría y privacidad (incluido el bloqueo de capturas del teclado) |

Los ajustes del teclado nunca muestran ni cambian identidad, contactos o sesión. Son una tarea aparte: abrirlos no trae la Main App. El engranaje no aparece dentro de vaultBoard, porque salir de esas pantallas las bloquea. El diccionario personal es el de Android y otros teclados pueden leerlo; los ajustes lo avisan.

## 7. Panel cripto

### 7.1 Pantalla independiente y contrato con el teclado **[implementado]**

El panel es `CryptoPanelActivity` (`feature-cryptopanel`): pantalla completa, inputs nativos, tarea propia, fuera de Recientes y con `FLAG_SECURE`. Se cierra y olvida todo al pasar a segundo plano; una rotación no lo cierra. El teclado, sea cual sea, solo necesita:

1. Un botón que llame a `CryptoPanel.open(context, hostPackage)`.
2. Al recuperar el campo la app de origen, insertar `CryptoPanel.pendingInsertion` (automático durante 2 s tras cerrarse el panel).
3. Si no se pudo comprobar la inserción, mostrar "Paste encrypted message" solo en esa app, hasta usarlo o cifrar otro mensaje.

El texto cifrado pendiente vive en memoria y no pasa por el clipboard del sistema. Las pantallas propias no cuentan como host ni cambian los timers del teclado.

**Flujo**

**Texto**: seleccionar texto → copiar → activar el teclado sobre un input activo → presionar el botón cripto. El panel lee el clipboard del sistema de forma fresca cada vez que se abre, sin listener persistente.

**Archivos**: no viajan por el IME ni por el clipboard (sección 14).

### 7.2 Estados del panel (post-autenticación)

- **`Loading`**: mientras corre el batch de auth + lectura de clipboard + matcheo + descifrado.
- **Estado A — Iniciar** (`Init(notice, waitingContactIds)`): select de contacto, input de mensaje y botón de cifrar. Si aún falta el primer mensaje del contacto elegido (sección 8), un aviso sustituye al formulario. `notice` explica por qué no se abrió el mensaje copiado: propio (y para quién), ya leído, fuera de sincronía, alterado, de otra versión o de remitente desconocido. Un mensaje alterado no impide leer otro del mismo texto copiado.
- **Estado B — Responder** (`Reply(contact, plaintext)`): muestra contacto, mensaje en solo lectura, botones "Responder" y "Salir". Ambos limpian el clipboard.

### 7.3 `CryptoPanelController` — batch orquestador

Orquestador fino: clipboard → `SecureDataAccess.transaction` → `MessageEngine`. Sin lógica criptográfica ni acceso directo a la DB.

- `inspectClipboard`: lee clipboard, trae contactos + estados en una sola sesión de DB, matchea y, si hay match, descifra y persiste en la misma transacción.
- `encrypt`: cifra, avanza y persiste `chainKeySend`/`counterSend`, y devuelve el texto, que queda en `PendingInsertion`. Un envío no confirmado no desincroniza al receptor (4.1).
- **Envío en High [implementado]**: usa la key que el panel conserva mientras está abierto (5.4).

### 7.4 Escritura dentro del panel

Los campos son nativos y se escriben con el propio teclado vaultBoard, garantizado por `KeyboardGate`. La autocorrección está desactivada. Escribir cuenta como actividad para el timer. Enter nunca envía; el envío siempre pasa por un botón.

### 7.5 Datos de contacto disponibles al panel

`MainDataController.data` expone `contacts: List<ContactSummary>`, poblado en el mismo batch de autenticación.

## 8. Intercambio QR — flujo unificado iniciador/secundador

Dos pantallas genéricas (`CreateQrScreen` / `ScanQrScreen`); el rol está codificado en el payload (`QrPayload.Init` vs `QrPayload.Response`). El escaneo pide el permiso `CAMERA` en runtime (`CameraPermissionGate`).

`HandshakeCompletionController` es el único orquestador de la mitad del handshake que toca la DB.

**QR v4 [implementado]**. El QR no es secreto; el riesgo es que quien controle el chat lo cambie o reenvíe uno viejo.

- **Un solo uso**: cada invitación se guarda en la DB (`invitations`) con el contenido exacto del QR y sus claves temporales. La primera respuesta válida la borra en la misma transacción que guarda el contacto. Una respuesta a una invitación usada, cancelada o ajena se rechaza.
- **Caducidad**: 15 minutos, 1 hora, 24 horas (por defecto) o 7 días. Se elige al crear cada invitación, junto al tipo; no hay un ajuste general. La fecha y la duración van en el QR, pero **decide la copia de quien invitó**. Quien responde las comprueba solo como aviso temprano, con 5 minutos de tolerancia entre relojes. Las caducadas se borran al desbloquear y al crear otra.
- **Claves temporales**: cada lado aporta un par X25519 nuevo, además del fijo. La sesión sale de los cuatro acuerdos entre las claves de ambos (`QrKeyExchange`). Al borrarse las temporales, robar después una clave privada no abre lo ya enviado, aunque se tengan los QR y los mensajes.
- **Sello**: la respuesta lleva 16 bytes de HMAC con una clave que solo tienen los dos, sobre la invitación tal como se recibió y la propia respuesta. Si alguien cambió algo (fecha, tipo, claves o cifrado ML-KEM), se rechaza. Un sello incorrecto **no gasta** la invitación.
- **Primer mensaje (solo Post-quantum)**: el sello avisa a quien invitó, no a quien responde, que no puede saber si le cambiaron la clave ML-KEM. Por eso quien responde **no puede escribir** hasta abrir el primer mensaje (texto o archivo) de quien invitó: demuestra que aceptó la respuesta y que la invitación llegó intacta. Al renovar no hay espera: sigue escribiendo con la sesión anterior (4.1). No sustituye al código de seguridad (sección 4): un impostor que cambie los dos códigos también puede enviar ese mensaje. La app lo explica a los dos: a quien invita, al mostrar la invitación y al terminar; a quien responde, junto a su código y en el panel.
- **Pendientes**: Contacts muestra las invitaciones sin responder; cada una se puede volver a mostrar o cancelar.

| Código | Standard | Post-quantum |
| --- | --- | --- |
| Invitación | 75 bytes | 1.259 bytes |
| Respuesta | 99 bytes | 1.187 bytes |

Recorrido:

- Funciona entero a distancia: invitación y respuesta se muestran igual (`ShareableQr`: QR, Share y Download). Share bloquea la app. La invitación continúa con Scan QR (también más tarde, desde Contacts) y la respuesta termina con Done.
- `ScanQrScreen` lee el código antes de autenticar (es público, y así no hay claves en memoria durante el selector), detecta si es invitación o respuesta y después pide el nombre, ya rellenado si el contacto existe. Solo hay una lectura activa a la vez.
- Escanear de nuevo la misma invitación, sin cambios y antes de que caduque, devuelve **la misma respuesta** (`AnsweredInvitation`, guardada con la sesión actual), por si se perdió al bloquear.
- Escanear a un contacto que ya existe (misma clave pública y mismo tipo) renueva su sesión y su nombre, sin duplicarlo, y conserva la verificación. La sesión anterior sigue hasta que la nueva funciona (4.1).
- Se rechazan con su propio aviso: el QR propio y los códigos caducados, con fecha futura, no pendientes, alterados o de otra versión.

**Qué no cubre**: que sustituyan los dos códigos desde el principio (solo lo detecta el código de seguridad, sección 4), ni una invitación falsa con la clave pública real de un contacto con quien aún no se ha recibido ningún mensaje: quien la hizo no puede leer nada, pero hay que repetir el intercambio. Con una conversación ya en marcha no la corta (4.1).

Las reglas están en `QrHandshake`, sin Android ni Keystore: `QrHandshakeTest` prueba a las dos personas y altera cada parte de los códigos.

## 9. Protección post-cuántica **[implementado]**

Protege los mensajes que alguien guarde hoy para descifrarlos en el futuro con un ordenador cuántico. Es el tipo **Post-quantum** de un contacto.

- **Híbrido**: X25519 + ML-KEM-768 (FIPS 203, BouncyCastle). Hay que romper los dos. El HKDF combina ambos secretos e incluye un resumen de los dos códigos completos (`QrKeyExchange`).
- **Intercambio**: quien invita envía una clave ML-KEM (1.184 bytes) y quien responde devuelve el secreto cifrado (1.088).
- **Un solo QR**: 1.259 bytes como máximo (caben 1.273), 117 cuadros por lado, con redundancia L. La imagen usa al menos 10 px por cuadro para resistir la compresión de los chats. Lo lee ZXing (`QrImage`), con la cámara a 1920×1080. En una imagen fija reintenta a varios tamaños, porque con códigos densos falla en algunos.
- **Clave temporal**: un par nuevo por invitación, que se borra al completarla, cancelarla o caducar. No hay clave ML-KEM fija: su único uso es entregar un secreto durante el intercambio, y crear el QR no pide la passphrase en Medium.
- **Siempre aleatoria, nunca derivada de la identidad X25519**: quien rompiera X25519 obtendría también esta clave.
- **Mensajes**: no cambian de formato ni de tamaño. AES-256 y HMAC-SHA256 ya resisten.
- **Clave cambiada en la invitación**: quien responde no la detecta, pero no puede escribir hasta recibir el primer mensaje (sección 8), así que no envía nada protegido solo por X25519.
- **Límites**: no protege si roban las claves de sesión del teléfono, ni los mensajes de contactos Standard, ni frente a quien ya tuviera un ordenador cuántico **durante** el intercambio (el sello se apoya en X25519). El QR muestra qué tipo se está usando antes de guardar el contacto.

## 10. Privacidad

Obligatoria: mientras la app o el teclado están abiertos no debe haber falencias de privacidad.

| Área | Mecanismo | Estado |
| --- | --- | --- |
| Capturas y grabación de pantalla | `FLAG_SECURE` siempre en la Main App, la biometría y el panel (`installSecureScreen` / `blockCaptures`). En el teclado, por defecto solo en momentos sensibles: pantallas de vaultBoard y campos de contraseña (`CapturePolicy`); bloquearlo siempre impediría capturar cualquier app. Settings → Privacy permite activar el modo estricto (siempre) | [implementado] |
| Recientes | La miniatura no muestra la última pantalla: `FLAG_SECURE` hace que Android la dibuje con el color de fondo del tema. El dibujo es del sistema y no admite icono ni blur propios | [implementado]; por comprobar en cada fabricante |
| Accesibilidad de terceros | Android 14+: `setAccessibilityDataSensitive` en la Main App y el panel (`installSecureScreen`), en los menús desplegables, que son otra ventana, y en el teclado cuando escribe en vaultBoard o en contraseñas; solo leen los servicios declarados como herramienta de accesibilidad. En todas las versiones, el IDS avisa de los servicios de terceros activos (11) | [implementado]; sin comprobar en Android 14+. El bloqueo total no es posible |
| Overlays / tapjacking | `Window.setHideOverlayWindows` en la Main App, el panel y la biometría: Android oculta las ventanas de otras apps. Usa el permiso normal `HIDE_OVERLAY_WINDOWS`. `filterTouchesWhenObscured` queda de respaldo; solo, un filtro de luz azul dejaría la app sin responder. No se aplica al teclado de uso diario | [implementado] |
| Autocompletado | La Main App y el panel se excluyen (`installSecureScreen`): Google u otro servicio no ve sus campos ni ofrece guardar la passphrase. En otras apps, ese servicio ve los campos con cualquier teclado; solo se evita en los ajustes de Android | [implementado] |
| Passphrase | Solo con el teclado vaultBoard seleccionado (6.2) | [implementado] |
| Predicción | Desactivada en todas las pantallas de vaultBoard, y sus emojis no pasan a Recientes; aprendizaje apagado por defecto (6.1) | [implementado] |
| Clipboard | El texto recibido no se puede seleccionar ni copiar (`ArchitectureTest`). Lo que uno mismo escribe en un campo sí se puede copiar. El ciphertext se limpia al Salir/Responder | [implementado] |
| Segundo plano | Bloqueo inmediato al salir de la Main App o del panel (5.8) | [implementado] |
| Red | Sin `INTERNET`/`ACCESS_NETWORK_STATE` (`tools:node="remove"`, por si una librería los pidiera) | [implementado] |
| Backups | `allowBackup=false` (nube) + `dataExtractionRules` que excluye todo, incluida la transferencia entre dispositivos (Android 12+) | [implementado] |

## 11. IDS local **[implementado]**

Detección local (sin Internet, sin Play Integrity) de condiciones que comprometen la ejecución. Módulo `core-ids` (`RiskScanner`, `AlertLog`, `AlertStore`, `RiskMonitor`); la interfaz está en `core-session/ui/RiskGate.kt` y `feature-settings/AlertsScreen.kt`.

| Alerta | Señales |
| --- | --- |
| Root | Binarios `su`, montajes de Magisk/KernelSU/APatch y sus paquetes, declarados en `<queries>` (la misma lista que `RootChecks.PACKAGES`) |
| App manipulada | Frida, Xposed/LSPosed o Substrate en las librerías, los hilos o las clases del propio proceso |
| Depurador | `Debug.isDebuggerConnected`, `TracerPid`, y app depurable en una compilación release |
| Firma alterada | SHA-256 del certificado distinto del oficial. **Inactiva** (`officialSignature = null` en `VaultBoardApplication`) hasta crear la clave de release (18.7) |
| Emulador | `Build.HARDWARE` y `Build.PRODUCT` |
| Accesibilidad | Una alerta por cada servicio de terceros activo; los preinstalados no cuentan |

No se usan: los puertos de Frida (exigen `INTERNET`), `test-keys` (falso positivo en ROM alternativas) ni tener el permiso de superposición (lo llevan muchas apps preinstaladas).

**Reacción**

1. Se escanea en cada desbloqueo, en la configuración inicial, al abrir el panel y en cada acción crítica. No hay vigilancia continua.
2. Al desbloquear, si hay alertas sin silenciar, se listan y hay que **confirmar con la huella o el PIN del teléfono**. El aviso del sistema repite qué se ha detectado, para no confundirlo con el desbloqueo. Después sigue la autenticación normal. Antes se escribía una palabra, pero un servicio de accesibilidad podía leerla y responder por el usuario.
3. Se pide **en cada desbloqueo mientras el riesgo siga presente**.
4. Con la sesión abierta, una alerta que el usuario no ha visto invalida la sesión (5.8).

**Settings → Alerts**: lista todo lo detectado alguna vez, con un interruptor por alerta para silenciarla, y permite escanear a mano. Solo aparece lo ya detectado, así que nada puede silenciarse por adelantado. Una alerta que desaparece y vuelve conserva su interruptor; en accesibilidad, solo si la app tiene la misma firma. **Silenciar pide autenticación** (`ConfirmAction`); volver a activar, no.

**Datos guardados**: DataStore propio, sin cifrar, porque se lee antes de desbloquear: tipo, primera y última fecha, si está silenciada y, en accesibilidad, el nombre del servicio y la firma de su app. Máximo 50 entradas. Si no se puede leer, nada se considera silenciado.

**Compilaciones debug**: depurador, emulador y firma nacen silenciados. Para simular detecciones, que se olvidan al cerrarse el proceso:

```bash
adb shell am start -n com.vaultboard.app/.RiskSimulationActivity --es risks TAMPERING,EMULATOR
```

Limitaciones aceptadas: un atacante con control total del dispositivo puede evadir la detección, y una comprobación que falla no cuenta como detección. El IDS eleva el costo y alerta al usuario; no garantiza la detección.

## 12. Modo pánico **[descartado]**

Un borrado total desde Settings, tras autenticarse, equivale a "Borrar almacenamiento" en los ajustes de Android o a desinstalar: elimina la DB, las claves de Keystore, los ajustes y la caché. No aportaba una protección propia, así que se retiró junto con el módulo vacío `core-panic`. La variante que sí la aportaría, una passphrase de coacción, está en el backlog.

## 13. Sistema de UI compartido

**Base existente [implementado]**:

- **`MenuScreen`**: shell único para pantallas y subpantallas, con título, descripción opcional, `blocks` con espaciado fijo, y scroll.
- **`SecurityAuthBlock`**: sección 5.5.
- **Campos** (`Fields.kt`): `VaultTextField` (único input de texto; muestra error o descripción debajo), `PassphraseField` (máscara y toggle de visibilidad) y `SelectField` (select nativo).
- **Validación** (`FieldValidation.kt`): el botón de acción queda siempre habilitado; al pulsarlo se validan todos los campos y cada error aparece bajo el suyo, actualizado en vivo hasta corregirlo. No se usan botones deshabilitados ni mudos para señalar datos faltantes. Las reglas viven fuera de la UI, con tests (`ContactNameValidator`, `PassphraseValidator`).
- **Acciones y estados**: `PrimaryButton` / `SecondaryButton` / `DestructiveButton`, `ErrorText` / `ErrorBlock` (siempre con salida), `LoadingBlock`, `EmptyState`, `DescriptionText`.
- **Listas y selección**: `ItemCard`, `OptionSelector`, `CheckboxRow`, `SecurityLevelSelector` (compartido por el wizard y el cambio de seguridad).
- **Textos** (`core-i18n`): todos los textos visibles están en `strings.xml`, por ahora en inglés. Agregar un idioma es agregar `values-xx/`. Los validadores devuelven tipos, no texto, y `Throwable.userMessage()` es el único paso de excepción a mensaje: nunca se muestra `e.message`.
- **`MainDestination` + `BottomNavBar`**: Contacts / Vault / Settings / About.
- **`VaultBoardTheme`**: contraste en modo oscuro, sin `fillMaxSize()` dentro del IME.

Las pantallas nuevas usan estos componentes e incluyen descripciones que explican su contenido y sus acciones. Con `targetSdk ≥ 35` el layout es edge-to-edge (insets).

## 14. Archivos cifrados **[implementado]**

Un archivo viaja como **adjunto `.vltb`** en cualquier chat. No pasa por el IME ni por el clipboard.

**Formato v1** (`VltbFile`, `FileCipher`):

```
"VLTB" | versión (1) | longitud del sobre (2) | sobre SK1 | cuerpo en bloques de 64 KiB
```

- **Sobre**: mensaje SK1 (versión 3) con la clave aleatoria del archivo, su nombre, tipo y compresión (0, reservado). Gasta un paso del ratchet y sirve igual para Standard y Post-quantum. Pegado como texto se rechaza sin gastar su clave.
- **Cuerpo**: AES-256-GCM por bloque. El nonce es la posición y la marca de último bloque, seguro porque cada clave cifra un solo archivo. Detecta bloques alterados, movidos o cortados.
- **Límite**: 100 MB por archivo. Sin compresión. Los metadatos de las fotos no se quitan: viajan cifrados hasta el contacto.

- **Resistencia cuántica**: el cuerpo resiste siempre (AES-256). La clave viaja en el sobre, con la protección de la sesión del contacto: resiste con Post-quantum, no con Standard (sección 9).
- **Hasta cuándo se puede abrir**: mientras no se guarda en el vault, depende del contacto y de los límites de 4.1 (100 claves pendientes, saltos de 1.000). Eliminar o renovar el contacto lo hace imposible; la app avisa al eliminarlo. Una vez guardado, ya no depende de nada de eso.

**Enviar**: panel → Attach file (sustituye al mensaje) → Encrypt and share. Se cifra según se lee, a una copia temporal de nombre aleatorio, y se abre la app de origen; si no acepta archivos, el menú Compartir.

**Recibir**: "Abrir con" o Compartir desde el chat (`ReceiveFileActivity`), o Vault → Open file. El archivo cifrado se copia al llegar, porque el permiso es temporal, y se procesa al desbloquear. Esperan hasta 5, por orden de llegada; uno nuevo nunca quita a otro, porque cualquier app puede enviarlos.

## 15. Vault **[implementado]**

Archivos y textos recibidos (`feature-vault`), con filtro por contacto.

- **Textos**: en la DB (`vault_items`). Save to vault, en el mensaje recibido del panel, es la única oportunidad: un mensaje se descifra una vez.
- **Archivos**: se conserva el cuerpo tal como llegó, cifrado, en `noBackupFilesDir/vault/`; su clave va en la DB. Nunca se escribe en disco una versión descifrada.
- **Al recibir**: se autentican todos los bloques antes de guardar, y el elemento y el ratchet se guardan en la misma transacción. Abrir otra vez el mismo adjunto lleva al elemento ya guardado.
- **Visor**: imágenes, texto (hasta 1 MB, por páginas) y PDF, en memoria. El marco limita la proporción a 4:1. El tipo se decide por el contenido. Un marco fijo evita saltos: la página anterior sigue visible hasta que la nueva está lista. Al tocar se abre a pantalla completa, con zoom hasta 5×; en un PDF, la zona visible se redibuja con más detalle al parar. Es una capa de la misma ventana (`FullScreenHost`), no un diálogo, para conservar sus protecciones.
- **Datos de quien envía**: el nombre se limita a 200 caracteres también al recibir, y si es largo se corta por el medio para que se vea la extensión. El tipo declarado no se usa: al exportar sale de la extensión, para que Android no añada otra.
- **Exportar y borrar**: usan `ConfirmAction` (5.5). Borrar elimina la fila, con la clave, y después el archivo. Exportar avisa de que la copia en Descargas queda sin cifrar.
- **High**: la passphrase se pide al entrar y la clave vive mientras la vista está abierta.
- **Borrar un contacto** no borra lo guardado: se conserva con el nombre que tenía.

## 16. Estructura del proyecto (módulos Gradle)

Capas con dependencias en una sola dirección: `app → feature-* → core-session / core-ui → core-domain ← core-storage`, y `core-messaging → core-domain + core-crypto + core-format`. `core-session` es la única capa que usa `core-storage` y `core-keystore`, salvo `app`, que crea la DB. **Ninguna feature depende de otra**, con una excepción: `feature-ime` abre el panel a través de `CryptoPanel` (7.1).

```
vaultBoard/
├── build-logic/          # convention plugins: vaultboard.android.{application,library,compose}, .jvm.library
├── gradle/libs.versions.toml   # única fuente de versiones
│
├── core-crypto/          (JVM)     X25519, HKDF, SymmetricRatchet, AeadCipher, FileCipher, Hashes, MessageLocator, Fingerprint, SafetyNumber, RatchetInit, KeyEncapsulation (ML-KEM)
├── core-format/          (JVM)     Sk1Header, Sk1Message, VltbFile, QrPayload, Base64Codec
├── core-domain/          (JVM)     model/ · repository/ (contratos) · data/ (SecureTransaction, SecureStoreOpener)
├── core-messaging/       (JVM)     MessageEngine, ratchet/, content/
├── core-keystore/        (Android) IdentityKeystoreWrapper, BiometricUnlock
├── core-storage/         (Android) Room + SQLCipher (internal), repositorios, RoomSecureStoreOpener,
│                                   DbKeyProvider, IdentityKeyProvider, PassphraseEnvelopeCipher · schemas/
├── core-ids/             (Android) RiskScanner, RiskMonitor, AlertStore · <queries> de paquetes conocidos
├── core-session/         (Android) SessionComponents · vault/ (SessionVault, HighKey, LockTimes) · lifecycle/ (SecureActivity, LockException) · data/ · ui/ (SecurityAuthBlock, RiskGate)
│                                   auth/ (EntryController, SecurityController, OwnKeyProtection)
│                                   files/ (PickFileButton, SharedCopies, saveToDownloads, decodeReducedImage)
├── core-ui/              (Android) theme/, components/, navigation/
├── core-i18n/            (Android) textos visibles (solo recursos)
│
├── feature-onboarding/   OnboardingWizardScreen
├── feature-auth/         LoginScreen
├── feature-contacts/     ContactsScreen, ContactDetailsScreen, VerifyContactScreen, DeleteContactScreen, handshake/
├── feature-vault/        VaultScreen, VaultController, FileViewer, IncomingFile, ReceiveFileActivity
├── feature-settings/     SettingsScreen, ChangeSecurityScreen, AlertsScreen, AboutScreen
├── feature-cryptopanel/  CryptoPanelActivity, CryptoPanelViewModel, PendingInsertion, CryptoPanel (conector)
├── feature-ime/          SecureInputMethodService, StripKeys, CapturePolicy
├── keyboard-latin/       LatinIME (código de AOSP/LineageOS, Java y C++) · UPSTREAM.md
│
└── app/                  shell: VaultBoardApplication, MainActivity
                          src/debug/: RiskSimulationActivity
```

Cada módulo declara sus propios componentes y permisos en su `AndroidManifest.xml`; se fusionan en `app`.

### 16.1 Cómo agregar una funcionalidad

1. **Datos**: en `core-domain`, el modelo y su repositorio; exponerlo en `SecureTransaction`. En `core-storage`, la entidad + DAO (`internal`), la implementación Room y **una migración de Room** (obligatoria desde la primera versión pública; esquema en `core-storage/schemas/`).
2. **Lógica pura**: módulo JVM propio o dentro de `core-messaging` si viaja como mensaje.
3. **UI**: módulo `feature-*` que depende de `core-session` + `core-ui` + `core-domain`, accede a datos solo vía `context.sessionComponents.secureDataAccess.transaction { … }` y expone su `MainDestination`.
4. **Conectar**: sumar el destino a `MainActivity` y la dependencia en `app`. Si debe abrirse desde el teclado, es una pantalla propia que el teclado lanza con un botón (7.1).

## 17. Seguridad — mecanismos

| Área | Mecanismo | Estado / detalle |
| --- | --- | --- |
| DB_KEY | Keystore (biometría) + `PassphraseEnvelopeCipher` | [implementado] |
| Identity private key | Keystore (sin auth) + `PassphraseEnvelopeCipher` | [implementado] |
| Storage | SQLCipher (AES), gateado por DB_KEY | [implementado] |
| Apertura de la DB | DB_KEY (256 bits aleatorios) como key raw de SQLCipher, sin PBKDF2 por apertura (`SqlCipherRawKey`) | [implementado]. Las DB creadas antes de este cambio no se pueden abrir: requiere reinstalación limpia |
| Estabilidad | Trabajo pesado fuera del hilo principal (`SecureDataAccess` abre la DB en `Dispatchers.IO` y serializa las operaciones); corrutinas de UI con `launchCatching` y `CoroutineExceptionHandler` en el scope del IME; StrictMode en debug (solo log) | [implementado] |
| Migraciones de esquema | Migraciones Room explícitas, sin `fallbackToDestructiveMigration`; esquemas congelados (actual: v9) | [implementado] (5.9) |
| Sesión | `SessionVault` único + matriz de invalidación (5.8) | [implementado] |
| Mensajería | X25519 + ratchet simétrico + AES-GCM, tolerante a pérdidas y desorden | [implementado] (4.1) |
| Post-cuántico | Híbrido X25519 + ML-KEM-768, por contacto | [implementado] (9) |
| DB abierta transitoriamente | `SecureDataAccess.transaction { }` | [implementado] |
| KDF | Argon2id fuera del hilo principal | [implementado] (5.1); LOW precalculado [implementado] |
| Passphrase brute-force | Argon2id y espera creciente tras 3 intentos (5.5). La respuesta sí dice si acertó. Si se copian los datos de la app no se puede probar ninguna: falta la clave del Keystore (5.1) | [implementado] |
| Privacidad de pantalla/accesibilidad | Sección 10 | [implementado]; accesibilidad sin comprobar en Android 14+ |
| Root / instrumentación | IDS con alerta confirmada con huella al desbloquear (11) | [implementado]; la comprobación de firma espera a la clave de release |
| Sustitución de QR (MITM) | Código de seguridad comparado de viva voz (4) | [implementado] |
| QR alterado, repetido o viejo | Invitaciones de un solo uso con caducidad y sello en la respuesta (8) | [implementado] |
| Robo posterior de la clave privada | Claves temporales por intercambio (8) | [implementado] en sesiones creadas con QR v4 |
| Red | Sin permisos de red | [implementado] |
| Backups | `allowBackup=false` + `dataExtractionRules` | [implementado] |
| Permiso de cámara | `CameraPermissionGate` en runtime | [implementado] |
| Almacenamiento externo | QR y archivos exportados vía `MediaStore` (API 29+); sin `WRITE_EXTERNAL_STORAGE` (minSdk 31) | [implementado] |

## 18. Hoja de ruta (etapa Public)

| Fase | Contenido |
| --- | --- |
| **0** | Alinear este documento con la etapa pública. **[hecho]** |
| **1. Estabilidad y auth** | Código completo; falta validar en Android 16/17 y otros fabricantes (18.1) |
| **2. UI y UX** | Verificación de contacto · LICENSE/NOTICE · plantilla de issues (18.2). **[hecho]** |
| **3. Teclado** | LatinIME + botón del panel cripto + ajustes propios del teclado + predicción apagada en vaultBoard (18.3). **[hecho]** |
| **4. Privacidad / IDS** | Ventanas superpuestas, accesibilidad e IDS (18.4). **[hecho]**, salvo lo que exige Android 14+ o la clave de release |
| **5. Post-cuántico** | Tipo de encriptación por contacto y ML-KEM híbrido (18.5). **[hecho]** |
| **6. Archivos + vault** | Archivos `.vltb` y vault (18.6). **[hecho]**, con pruebas pendientes |

Cada fase se detalla y se acuerda antes de escribir código. En las secciones siguientes, **Acordado** es decisión tomada, **Por definir** se resuelve con el responsable del proyecto al empezar la fase, y **Propuesta** es solo una sugerencia sin aprobar.

### 18.1 Fase 1 — orden de implementación (acordado)

1. **Toolchain y SDK** (commit aislado) — **[hecho; validado en Android 12, falta Android 16/17]**: Gradle 9.9, AGP 9.5 y Kotlin 2.5 (plugin de compilador de Compose), `minSdk 31`, `targetSdk`/`compileSdk` a la última estable, edge-to-edge, eliminar `WRITE_EXTERNAL_STORAGE`.
2. **Estabilidad** — **[hecho]**: KDF y apertura de DB fuera del hilo principal, captura de excepciones en todas las corrutinas, StrictMode en debug, SQLCipher con key raw (reinstalación limpia).
3. **Sesión** — **[hecho]**: regla de ciclo de vida compartida por la Main App y el panel (5.8), entrada que respeta la sesión activa e invalidación al ir a segundo plano, con una excepción de 1 minuto para la galería.
4. **Auth** — **[hecho]**: KDF de LOW precalculado, biometría directa en LOW y loading en Medium/High (5.1, 5.6).
5. **Teclado obligatorio** — **[hecho; sustituye al teclado interno]** (6.2).
6. **`FLAG_SECURE`** — **[hecho]**: Main App, biometría, panel y teclado (con modo estricto opcional), y miniatura de Recientes sin contenido (sección 10).
7. **Ratchet** — **[hecho]**: identificadores independientes de la cadena, saltos de hasta 1.000, claves saltadas (100), avisos de propio / ya leído / fuera de sincronía, QR v2 (4.1, 8).
8. **High en el panel** — **[hecho]**: key viva mientras el panel está abierto; envío funcional en High.
9. **Room** — **[hecho]**: esquema v3 congelado como base pública y migraciones probadas con `MigrationTestHelper` (5.9).

Verificación: tests de `MessageEngine` (perdidos, fuera de orden, relectura, envío no confirmado), StrictMode sin violaciones y pruebas en dispositivo en los 3 niveles (rotación, segundo plano, galería, pantalla apagada, cambio de host, envío en High).

**Falta para cerrar la fase 1** (validación, no código):

- Android 16/17: arranque, edge-to-edge, apertura del panel desde el teclado y biometría. Solo se ha probado en Android 12 y 13 (Xiaomi/MIUI).
- Otros fabricantes: miniatura de Recientes y teclado en campos de contraseña.

### 18.2 Fase 2 — UI y UX **[hecho]**

**Objetivo**: que un contacto agregado a distancia sea verificable y que el proyecto pueda abrirse al público.

1. **Verificación de contacto** — hecha (sección 4). Decisiones: 60 dígitos (40 hasta el QR v4), siempre explícita, avisos en la lista y en el panel.
2. **Modo pánico** — descartado (sección 12).
3. **Publicación** — `LICENSE`, `NOTICE` y plantilla de issues listos. README, política de privacidad y el resto de 18.7 se hacen antes de crear el repositorio remoto, al terminar las fases.

**Validada** en dos teléfonos (Android 12 y 13, Xiaomi/MIUI): actualización sin desinstalar, comparación del código e intercambio repetido. Los tests de dispositivo se ejecutaron en Android 12.

### 18.3 Fase 3 — Teclado **[hecho]**

**Objetivo**: que vaultBoard sirva como teclado de uso diario; sin eso no se adoptará.

- *Hecho*: LatinIME integrado en `keyboard-latin` y recortado (6.1), ajustes separados (6.3), y nuestro teclado y clipboard eliminados.
- *Probado* en Android 13 (Xiaomi/MIUI); falta Android 12, 16/17 y otros fabricantes (18.1).
- *Limitación conocida*: no hay escritura deslizando; depende de una biblioteca cerrada de Google.
- *Compilar*: necesita el NDK 28.2.13676358. En debug solo se compila `arm64-v8a`; release incluye las cuatro arquitecturas.

**Terminada cuando**: escribe a diario con acentos, símbolos y emojis, y el flujo del panel funciona igual que hoy.

### 18.4 Fase 4 — Privacidad e IDS

**Objetivo**: detectar lo que compromete la ejecución, avisar y dificultar el acceso.

- *Hecho*: ocultar ventanas superpuestas y restringir la accesibilidad (10); detección, alerta con palabra y vista Alerts (11).
- *Cambio sobre lo previsto*: todas las alertas piden la palabra y cada una se silencia por separado, en lugar de una opción general. Así quien usa un servicio de accesibilidad o rooteó su teléfono decide sobre eso sin perder el resto de avisos.
- *Probado* en Android 13 (2026-12-23): root con una app vacía que usa el identificador de Magisk, depurador real, servicio de accesibilidad real, ventana flotante real, y app manipulada y emulador simulados; palabra, interruptores y alerta nueva con la sesión abierta.
- *Falta*: `setAccessibilityDataSensitive` en Android 14+; un root real; la comprobación de firma, con la clave de release (18.7).

**Terminada cuando**: cada señal acordada se provoca en un dispositivo de prueba y la reacción es la descrita, sin falsos positivos en teléfonos normales.

### 18.5 Fase 5 — Post-cuántico **[hecho]**

**Objetivo**: que los mensajes guardados hoy no puedan leerse en el futuro con un ordenador cuántico.

- *Hecho*: tipo de encriptación por contacto, Post-quantum híbrido en un solo QR (9), datos del contacto con nombre editable, y verificación que cubre las dos claves (4).
- *Decidido*: el doble ratchet pasa a una fase posterior; "sin ratchet" se descarta; los contactos existentes siguen como Standard sin repetir el intercambio.
- *Probado* por el responsable del proyecto en dos teléfonos (Android 12 y 13, Xiaomi/MIUI) el 2026-12-23.

### 18.6 Fase 6 — Archivos y vault **[hecho]**

Secciones 14 y 15. Probado en Android 12 y 13 con imágenes y PDF.

**Falta probar**: el intercambio QR v4 entre dos teléfonos (cámara, e imagen enviada por chat), cierre del selector al bloquear (tiempo, Inicio, Recientes, pantalla apagada) desde Vault, Leer QR y el panel, también con botones de navegación, zoom, los tiempos configurables, los QR en Medium, archivo cercano a 100 MB, nivel High, abrir dos veces el mismo adjunto, abrir uno propio, uno alterado y uno ajeno, el buscador del selector con nuestro teclado, guardar textos y borrar un contacto con elementos guardados.

### 18.7 Antes de publicar el repositorio

- **Historial de git**: **[resuelto]** el 2026-12-22 se retiraron de todos los commits la DB de prueba y `gradle-8.7-bin.zip` (128 MiB, por encima del límite de GitHub). Los identificadores de los commits cambiaron. Los autores usan un correo `noreply`.
- **Release**: hoy solo se han probado compilaciones debug. Faltan firma propia (custodiada fuera del repositorio), minificación con reglas para SQLCipher y BouncyCastle, y prueba de actualización entre versiones. Una app debug no se puede actualizar a una release: la firma cambia y obliga a reinstalar.
- **About [pendiente]**: actualizar los enlaces (repositorio y soporte reales), los archivos soportados, la información de la app y las licencias. Las licencias deben poder leerse en la app: lo pide Zetetic para SQLCipher.
- **Firma en el IDS**: poner el SHA-256 del certificado de release en `officialSignature` (`VaultBoardApplication`). Mientras sea `null`, una copia alterada no se detecta.
- **Versión**: `versionName` sigue en `0.3-CP3` y `versionCode` en 1; acordar la numeración pública.
- **Requisitos de Google Play** (sección 1): revisar permisos, política de privacidad y declaración de uso como teclado.

### Backlog (fuera de esta etapa)

- Soportar archivos de audio y vídeo.
- Respaldo / recuperación de identidad y contactos.
- Doble ratchet como tercer tipo de encriptación (código 2 ya reservado). Es la parte más compleja y alarga cada mensaje.
- Rotación del par de identidad raíz.
- Passphrase de coacción: una segunda passphrase que, al escribirla en el login, borra todo. No aplica en Low y necesita diseño propio (riesgo de borrado accidental, sin respaldo).
- Minimización fina de memoria en Medium/High.
- Revisión de edge cases de ventana flotante.

## 19. Cómo retomar el desarrollo

**Estado** (2026-12-23): fases 1 a 6 en `main`. Quedan pruebas de la fase 6 (18.6) y lo previo a publicar (18.7). No hay repositorio remoto: se crea al terminar las fases.

**Forma de trabajo acordada**

- No asumir nada: las dudas se resuelven antes, se prioriza la simplicidad y se acuerda cada fase antes de escribir código.
- Comunicación concisa, con contexto general; el detalle, solo cuando se analiza un punto concreto.
- Cada paso se prueba en un teléfono real antes de su commit. Los commits y el push se hacen cuando se piden.
- **Una sola implementación por acción.** Antes de escribir algo se busca si ya existe, y se amplía. Así una mejora futura cambia un solo sitio. Una segunda implementación o librería para lo mismo se consulta antes y se justifica aquí.

**Compilar y verificar** (JDK 17; `ANDROID_HOME` apuntando al SDK), de una en una y con `--no-parallel --max-workers=2`, porque consumen mucha memoria:

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest :core-domain:test :core-crypto:test :core-format:test :core-messaging:test
./gradlew lintDebug
./gradlew :core-storage:assembleDebugAndroidTest   # migraciones y SQLCipher, en dispositivo
```

Los tests de dispositivo se instalan como app aparte (`com.vaultboard.corestorage.test`) y no tocan los datos de vaultBoard. En MIUI hay que aceptar el aviso "Instalar" en el teléfono y `connectedAndroidTest` puede fallar; se ejecutan con `adb install -t` y `adb shell am instrument -w com.vaultboard.corestorage.test/androidx.test.runner.AndroidJUnitRunner`.

**Puntos delicados**

- Un cambio en `SafetyNumber` hace que dos versiones muestren códigos distintos para el mismo contacto, como si hubiera un ataque.
- Actualizar BouncyCastle puede dejar a todos fuera si cambia Argon2id: `PassphraseKdfTest` lo comprueba con un valor fijo.
- Un cambio en `Sk1Header`, `QrPayload` o `RatchetInit` rompe la compatibilidad entre teléfonos: exige subir la versión del formato.
- Un cambio de tablas exige migración (5.9). Desinstalar la app borra la identidad y los contactos, y no hay respaldo.
- Ninguna salida a otra app debe mantener la sesión abierta, salvo que tenga que volver con un resultado, y solo mediante `LockException` (5.8).
- Las pruebas de mensajería necesitan dos teléfonos con la misma versión.
