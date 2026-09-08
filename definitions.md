# Secure Keyboard — Documentación del Proyecto

## 1. Resumen

Teclado Android nativo orientado a privacidad, que funciona como una capa de cifrado sobre cualquier aplicación de mensajería (WhatsApp, Telegram, SMS, etc.). El teclado inserta texto directamente en la app activa sin depender de sus APIs. La aplicación no requiere Internet: cualquier medio de mensajería actúa únicamente como transporte del ciphertext.

**Enfoque del proyecto**: privacidad del contenido, no anonimato del transporte. Se asume que el medio de mensajería ya revela quién habla con quién frente a un observador externo; el objetivo es que el contenido sea indescifrable para cualquiera excepto el destinatario.

## 2. Features principales

- Teclado Android nativo, 100% Compose, agnóstico de la app host.
- Cifrado de mensajes: texto plano cifrado antes de insertarse; detección y descifrado automático del lado receptor.
- Identidad criptográfica: par de claves X25519 por usuario, protegida con doble capa (Keystore + passphrase).
- Intercambio de identidad vía QR (handshake iniciador/respondedor).
- Contactos: identidad asociada a clave pública + fingerprint verificable.
- Modo pánico: destrucción de claves propias y de contactos (placeholder, sin implementar).
- Clipboard propio con historial (memoria + 4 entradas), sin listener persistente del sistema.
- Wizard de configuración inicial: verifica biometría, permite elegir nivel de seguridad (Low/Medium/High), crea identidad y base de datos.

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

### Routing tag (identificación de contacto)

- **Con ratchet**: `tag = HMAC(chain_key_receive, "routing")[:8]`. Avanza por mensaje.
- **Sin ratchet (futuro)**: `tag = HMAC(publicKey, "routing")[:8]` — estático.

Misma función (`RoutingTag.derive(key)`) en ambos casos; solo cambia qué key recibe el caller según `ratchetMode`.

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

Regla de diseño: **la biometría solo protege el DB_KEY** (es el único gate biométrico real de la app). La identity private key, una vez dentro de la DB (que ya exigió biometría para abrirse), solo requiere passphrase — nunca un segundo prompt biométrico. Esto evita doble-prompt y mantiene consistencia: "estás dentro de la app" (biometría) es distinto de "puedes usar tu identidad para firmar/derivar" (passphrase).

En LOW, la passphrase es `""` — mismo código, sin caso especial. En MEDIUM/HIGH es real.

**Garantía de diseño**: un atacante con acceso completo a Keystore (ej. bypass biométrico) pero sin la passphrase no puede generar un envelope válido ni leer la DB real — la cadena `PassphraseEnvelope → WrappedKeyMaterial → secreto final` exige resolver primero la capa de passphrase (independiente de Keystore), y solo entonces la capa de Keystore aporta algo. Ningún atajo invierte ese orden.

### 4.2 Niveles de seguridad (Low/Medium/High)

Nivel **global de la app**, no configurable por contacto. Main App y Teclado (IME) comparten un único proceso, un único vault de sesión (`SessionVault`) y un único modelo de niveles — no hay sistemas paralelos que sincronizar.

| Nivel      | Passphrase de usuario | Frecuencia de re-confirmación                                                                                                        |
| ---------- | --------------------- | ------------------------------------------------------------------------------------------------------------------------------------ |
| **Low**    | No (`""`)             | Solo biometría, una vez por sesión                                                                                                   |
| **Medium** | Sí                    | Biometría de entrada una vez; passphrase se re-pide solo para operaciones que usan la identity private key (ej. firmar handshake QR) |
| **High**   | Sí                    | Passphrase en cada acción crítica; DB_KEY nunca persiste entre operaciones                                                           |

Reglas de acceso por tipo de operación:

- **Leer/escribir DB** (contactos, mensajes, ratchet state): requiere `DB_KEY`. LOW/MEDIUM lo reutilizan de `SessionVault` (cacheado en memoria durante la sesión); HIGH lo deriva y descarta por operación.
- **Usar identity private key** (firmar pubkey de contacto en el handshake): requiere passphrase, no biometría (la biometría ya se satisfizo para llegar a la DB). En MEDIUM esto significa pedir passphrase de nuevo para esta operación específica aunque el DB_KEY ya esté cacheado — es la única excepción documentada al patrón "solo biometría" de MEDIUM.

### 4.3 `level_app` vs `level_db`

Dos valores separados, con propósitos distintos:

- **`level_app`**: persistente, fuera de la DB (`SecurityLevelStore`, DataStore). Es lo único que la app puede saber antes de desbloquear la DB — decide qué UI de login mostrar (solo biometría si Low, passphrase+biometría si Medium/High).
- **`level_db`**: fuente de verdad real, columna en `app_settings` dentro de la DB ya desbloqueada.

Tras cada desbloqueo exitoso, `AppUnlockController.syncLevelWithDb()` compara ambos: si difieren, `level_app` se sobreescribe silenciosamente con el valor de `level_db` (self-healing). Esto cierra cualquier ventana de degradación por manipulación externa de `level_app`.

### 4.4 Flujo de entrada (cada apertura de app/IME)

1. Leer `level_app`.
2. **No existe** → Wizard (sección 6).
3. **Existe** → resolver **passphrase primero, biometría después** (nunca al revés — evita depender de un IV que aún no se puede obtener sin la passphrase):
   a. `AppUnlockController.resolveInnerWrapped(passphrase)` — desenvuelve el `PassphraseEnvelope` persistido del DB_KEY (passphrase `""` en Low) → recupera `WrappedKeyMaterial` (ciphertext + IV) en memoria.
   b. Con el IV ya disponible, se arma el `Cipher` de decrypt de Keystore.
   c. Un solo gate biométrico (`BiometricGateActivity`) autentica ese Cipher.
   d. `AppUnlockController.completeUnlock(...)` → `DbKeyProvider.unwrap(...)` → DB_KEY raw → `SessionVault.adoptUnlockedDbKey(...)` (retiene si Low/Medium, descarta si High).
   e. `syncLevelWithDb()`.

### 4.5 `SessionVault` — retención de DB_KEY

`SessionVault` es lógica pura de estado/decisión (sin UI, sin biometría) y es el **único punto que retiene o descarta el DB_KEY**. Ningún consumidor (IME, panel cripto) toca el `ByteArray` crudo fuera de su API:

```kotlin
suspend fun <T> withDbKey(freshKeyForHighLevel: ByteArray? = null, block: suspend (ByteArray) -> T): T
```

- **Low/Medium**: reutiliza la key cacheada en el vault.
- **High**: exige que el caller ya haya derivado una key fresca (vía `AuthenticatedStorageAccess`, por operación) y la zeroiza automáticamente al salir del bloque, sin importar el resultado.

Esto centraliza la política de retención en un solo lugar: cada operación (ej. `CryptoPanelController.onEncryptAndSend`) solo decide _si_ necesita derivar una key fresca para High (`freshKeyForHighOrNull`), pero nunca gestiona su ciclo de vida manualmente.

**Regla general de minimización**: cada consumidor carga en RAM solo lo que necesita puntualmente. El IME nunca carga el dataset completo de contactos — busca por routing tag y trae un solo `ContactEntity` para usar su key y descartarla. Main App (cuando exista esa pantalla) carga solo una proyección liviana (nombre + ratchetMode) para listar, no las claves.

### 4.6 Host activo y regla de foco único

Al desbloquear (nace la sesión), `SessionVault.registerHost()` registra un único `activeHostContext` (packageName + timestamp). Si cambia el host activo o compiten Main App/Teclado por foco, quien pierde el foco invalida su sesión — pendiente de enganchar en los triggers reales (minimizar, salir, bloquear pantalla, ventana flotante, pérdida de foco); **no implementado aún**, queda para la siguiente sesión de desarrollo junto con el resto del sistema de cierre/bloqueo automático.

## 5. Intercambio QR — protocolo iniciador/respondedor (implementado)

No puede haber dos iniciadores simultáneos. El primer QR generado fija las condiciones; el segundo dispositivo las resuelve/acepta.

**Flujo:**

1. **A (iniciador)** genera QR tipo `INIT`: `{ type=0, version, pubkey, ratchet_mode }`.
2. **B (respondedor)** escanea, valida compatibilidad, genera QR tipo `RESPONSE`: `{ type=1, version, pubkey }`.
3. **A** escanea el QR de B, valida `type == RESPONSE` y `version`.
4. Ambos derivan el mismo `shared_secret` vía ECDH (X25519).

**Gating por nivel durante el handshake** (creación de contacto se divide en compartir pubkey + firmar pubkey de contacto):

| Nivel  | Compartir pubkey propia (lee DB)  | Firmar pubkey del contacto (usa identity private key)    |
| ------ | --------------------------------- | -------------------------------------------------------- |
| Low    | Solo biometría (ya activa)        | Solo biometría (passphrase `""`)                         |
| Medium | Solo biometría (DB_KEY cacheado)  | **Passphrase** (excepción al patrón de Medium — ver 4.2) |
| High   | Passphrase (DB_KEY por operación) | Passphrase                                               |

**Handshake asíncrono (`PendingHandshake`, diseñado, no implementado)**: registro con `id, role, version, peerPubKey (nullable), createdAt`, uno activo a la vez.

**Validado en dos dispositivos físicos reales**: mismo hash de `shared_secret` en ambos extremos.

## 6. Wizard de configuración inicial (implementado, CP7)

Vive únicamente en Main App — no hay wizard duplicado en el IME. Si el IME detecta ausencia de `level_app` al pulsar el botón crypto, lanza Main App (que a su vez lanza el wizard) y minimiza el host que invocó el teclado (no tiene sentido volver a una app de mensajería sin contactos configurados).

**Flujo:**

1. `BiometricAvailability.isAvailable()` — si no hay biometría configurada en el dispositivo, se muestra un placeholder y la app queda inutilizable (sin acceso a panel cripto ni Main App bajo ninguna circunstancia; no hay degradación).
2. Bienvenida + selección de nivel (radio Low/Medium/High con descripción breve de cada uno). Botón continuar solo habilitado con selección.
3. Si Medium/High: 2 inputs password con validación (`PassphraseValidator`): mínimo 12 caracteres, 4/4 grupos obligatorios (mayúscula, minúscula, número, especial), coincidencia entre ambos campos.
4. Al confirmar (`WizardController.completeSetup`), en este orden exacto:
   a. Generar DB_KEY, envolver con Keystore (single biometric prompt vía `BiometricGateActivity`), envolver de nuevo con passphrase (`PassphraseEnvelopeCipher`).
   b. Abrir la DB (SQLCipher) con el DB_KEY raw recién generado.
   c. Generar identidad X25519 (`IdentityGenerator`).
   d. Envolver private key con Keystore (`IdentityKeyProvider`, sin gate biométrico — ver 4.1), envolver de nuevo con passphrase.
   e. Insertar en DB: `IdentityEntity` (pubkey en claro + private key doblemente envuelta) y `AppSettingsEntity` (level_db).
   f. Limpiar de RAM: private key en claro (zeroize), estructuras intermedias.
   g. Persistir `level_app` y el `PassphraseEnvelope` del DB_KEY en `SecurityLevelStore` (fuera de la DB — necesario para poder empezar a desenvolver el DB_KEY en el próximo arranque).
   h. Poblar `SessionVault` con el DB_KEY (retenido si Low/Medium, descartado si High).
5. Pantalla vacía con mensaje de éxito (placeholder — pendiente de diseño real en la siguiente sesión).

## 7. Seguridad — mecanismos y remediaciones

| Área                           | Mecanismo                                                      | Remediación / detalle                                                                                                            |
| ------------------------------ | -------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------- |
| DB_KEY                         | Keystore (biometría) + `PassphraseEnvelopeCipher` (passphrase) | Doble capa; sin passphrase correcta, AEAD falla antes de llegar a Keystore                                                       |
| Identity private key           | Keystore (sin auth) + `PassphraseEnvelopeCipher` (passphrase)  | Misma doble capa que DB_KEY; protegida sin depender de un segundo prompt biométrico                                              |
| Storage de contactos/identidad | SQLCipher (AES)                                                | Gateado por DB_KEY; validado con `adb pull`/`run-as` sin texto en claro en hexdump                                               |
| Clipboard                      | Solo ciphertext lo toca                                        | El plaintext de respuesta se compone dentro del panel, nunca pasa por el clipboard del sistema                                   |
| Pantalla                       | `FLAG_SECURE`                                                  | Validado sobre el overlay del IME                                                                                                |
| Backups                        | `allowBackup=false`                                            | Sin export de claves de Keystore a backups en la nube                                                                            |
| Modo pánico                    | Wipe de claves propias + contactos                             | Placeholder, sin implementar                                                                                                     |
| Root/instrumentación runtime   | Verificación mínima (no bloqueante)                            | Pendiente — se implementará en checks básicos (binarios `su`, build tags) sin librería externa; no bloqueante para el MVP actual |
| Passphrase brute-force         | KDF lenta (Argon2id)                                           | Sin oráculo de verificación; ataque offline requiere recomputar la KDF por intento                                               |
| Accesibilidad (panel cripto)   | Sin soporte a `AccessibilityService` de terceros               | Pendiente, requisito duro antes de construir `CryptoPanelView`                                                                   |

### Amenaza central que motiva el diseño

Un atacante con acceso físico al dispositivo **desbloqueado** no debe poder: ver contactos/claves sin passphrase (si configurada), descifrar mensajes bajo Medium/High sin passphrase, ni recuperar la identity private key solo con acceso a Keystore comprometido (ver 4.1).

## 8. Estructura del proyecto (módulos Gradle)

```
secure-keyboard/
├── app/
│   ├── ime/           # Teclado completo: layout Compose, IME service, modos,
│   │                    shift 3-estados, clipboard watcher, PanelDisplay
│   ├── panel/         # Panel cripto: CryptoPanelState, ClipboardInspector, CryptoPanelController,
│   │                    ClipboardAccess/TextInserter (interfaces), ClipboardHistory,
│   │                    SystemClipboardWatcher, ClipboardPanelView
│   ├── session/       # SessionVault, AppEntryController, AppUnlockController, WizardController,
│   │                    SecurityLevelStore, SecurityLevel (enum), BiometricAvailability,
│   │                    BiometricGateActivity, BiometricGateChannel, PassphraseValidator,
│   │                    OnboardingWizardScreen, LoginScreen, MainActivity
│   ├── ui/qr/         # Generación/lectura QR, handshake iniciador/respondedor
│   ├── ui/theme/      # Tema Compose con color dinámico del sistema
│   └── test/          # Activities de validación manual (no forman parte de la UI final)
├── core-crypto/       # X25519 (IdentityGenerator), ratchet, HKDF, AEAD, RoutingTag — Kotlin puro
├── core-keystore/     # IdentityKeystoreWrapper (configurable con/sin auth requerida), BiometricUnlock
├── core-storage/      # Room+SQLCipher, DbKeyProvider, IdentityKeyProvider, PassphraseEnvelopeCipher,
│   │                    PassphraseKdf, WrappedKeyMaterialCodec, AuthenticatedStorageAccess,
│   │                    entidades (ContactEntity, IdentityEntity, AppSettingsEntity, RatchetStateEntity)
│   │                    y DAOs correspondientes
├── core-format/       # QrPayload, Sk1Header/Sk1Message/Base64Codec — Kotlin puro
└── core-panic/        # Lógica de wipe — placeholder, sin implementar
```

**Nota sobre dependencias de Android**: los módulos `core-*` se mantienen libres de dependencias de Android salvo excepción documentada (`core-keystore`, `core-storage`).

## 9. Plataforma y stack

- **Lenguaje**: Kotlin 100%, sin Java.
- **UI**: Jetpack Compose en todo el proyecto, incluido el teclado.
- **Min SDK**: 26 (Android 8.0).
- **Cripto**: X25519, HKDF, AES-GCM, Argon2id (BouncyCastle).
- **Persistencia**: Room sobre SQLCipher (`net.zetetic:sqlcipher-android`); `androidx.datastore:datastore-preferences` para `level_app` y el envelope del DB_KEY (fuera de la DB, necesarios antes de poder abrirla).
- **QR**: ZXing core (generar) + ML Kit Barcode Scanning on-device (leer). Cámara: CameraX.
- **Biometría**: `androidx.biometric`, orquestada exclusivamente vía `BiometricUnlock` (core-keystore) y `BiometricGateActivity` (app/session) — nunca invocada directo desde IME o pantallas de feature.
- **Íconos**: `androidx.compose.material:material-icons-extended`.
- **Compose dentro de un `InputMethodService`**: wiring manual de `LifecycleOwner`/`ViewModelStoreOwner`/`SavedStateRegistryOwner` (`ComposeIMEOwners`), atado tanto al `ComposeView` como al decor view de la ventana del servicio.
- **Sin React Native** — núcleo 100% nativo.

## 10. Pauta de dependencias de terceros

- Preferir siempre APIs oficiales de Android SDK/AndroidX antes que librerías de terceros.
- Cuando sea estrictamente necesaria una librería de terceros: código abierto, licencia permisiva, historial real de auditoría pública.
- No reinventar primitivas criptográficas propias.
- Evitar librerías de conveniencia para lo no crítico.

**Excepciones activas**: BouncyCastle (MIT), ZXing core (Apache 2.0), ML Kit Barcode Scanning (oficial Google), `net.zetetic:sqlcipher-android` (SQLCipher Community Edition), `androidx.compose.material:material-icons-extended`, `androidx.datastore:datastore-preferences` (oficial AndroidX).

## 11. Directrices generales de desarrollo

- Priorizar simplicidad: menor cantidad de puntos de falla por sobre features adicionales.
- **Evitar lógica duplicada agresivamente**: cuando dos componentes tienen variación mínima, se unifican en uno solo con parámetros (ej. `PassphraseEnvelopeCipher` reemplazó a `DbEnvelope`/`IdentityEnvelope`; `PassphraseKdf` y `WrappedKeyMaterialCodec` son helpers compartidos únicos).
- No asumir ni suponer comportamientos no acordados explícitamente — ante ambigüedad, se resuelve primero, se codea después.
- Los módulos `core-*` libres de dependencias de Android salvo excepción documentada.
- Ninguna operación sobre datos Critical/High debe cachear claves o resultados en memoria más allá de la operación puntual.
- **Separación de responsabilidades por capa**:
  - **Orquestadores** (`AppUnlockController`, `WizardController`): secuencian el flujo, nunca retienen ni gestionan el ciclo de vida de secretos.
  - **Consumidores** (`CryptoPanelController`, futuras pantallas): son dueños del secreto que consumen — lo obtienen, usan y liberan dentro de su propio scope (`SessionVault.withDbKey`).
  - **`SessionVault`**: única política de retención de DB_KEY, sin lógica de negocio ni UI.
- Main App y Teclado comparten un único proceso, un único vault de sesión y un único modelo de niveles de seguridad.
- Minimizar superficie de ataque activamente (ej. clipboard sin listener persistente 24/7).

**Pendientes abiertos, no bloqueantes:**

- Sistema de cierre/bloqueo automático de sesión (triggers de invalidación: minimizar, salir, bloquear dispositivo, ventana flotante, pérdida de foco) — `SessionVault.invalidate()` existe pero no está enganchado a estos triggers reales aún.
- Mejoras de UI/UX del wizard y pantalla post-wizard (hoy son placeholders funcionales, sin diseño final).
- Gate biométrico + `CryptoPanelView` para el caso "ya existe `level_app`" al pulsar crypto en el IME (hoy solo está resuelto el caso "app nueva → lanzar wizard").
- Botón Main App en el teclado ya funcional (`startActivity`); falta contenido real más allá de la pantalla de bienvenida placeholder.
- Restricción de accesibilidad en el input del panel cripto.
- Verificación de root (mínima, no bloqueante).
- Minimización fina de memoria en niveles Medium/High.
- Modo pánico (`core-panic`).
- Modos de ratchet "sin ratchet" y "ratchet completo".
- Fork de AOSP LatinIME — evaluar solo si el producto lo justifica.

## 12. Entorno de desarrollo

Sin Android Studio: JDK 17, Android command-line tools, Gradle wrapper (Kotlin DSL), AGP 8.5.2, Kotlin 1.9.24, KSP 1.9.24-1.0.20. Editor: VS Code + extensión Kotlin (LSP). Deploy/debug: `adb` + `logcat`.

**Regla de logging**: nunca loguear texto plano, claves, ni operaciones criptográficas.

## 13. Estado actual — CP7 (Wizard, sesión y seguridad de entrada)

### Completado

**Modelo de seguridad de doble capa** (sección 4.1): tanto DB_KEY como identity private key protegidos por Keystore + `PassphraseEnvelopeCipher`, con la distinción de que solo DB_KEY exige biometría a nivel de Keystore.

**`core-storage`**:

- `PassphraseEnvelopeCipher` (unifica el antiguo `DbEnvelope`/`IdentityEnvelope`), `PassphraseKdf`, `WrappedKeyMaterialCodec` — sin lógica duplicada entre capas de passphrase.
- `IdentityKeyProvider` (análogo a `DbKeyProvider`, alias propio, sin auth requerida).
- `IdentityEntity`, `AppSettingsEntity` (con sus DAOs) — registradas en `SecureDatabase`.
- `AuthenticatedStorageAccess` actualizado al nuevo `PassphraseEnvelopeCipher`.

**`core-keystore`**:

- `IdentityKeystoreWrapper` ahora acepta `requireUserAuthentication: Boolean` — permite wrapping keys con o sin gate biométrico según el caso de uso.

**`app/session`** (nuevo, completo para el alcance de esta sesión):

- `SecurityLevel` (enum), `SecurityLevelStore` (persistencia de `level_app` + envelope del DB_KEY, DataStore).
- `BiometricAvailability`, `BiometricGateChannel`, `BiometricGateActivity` (trampolín translúcido, single biometric prompt reutilizable por IME y Main).
- `SessionVault` (refactorizado): `withDbKey`/`adoptUnlockedDbKey` como única política de retención, sin lógica de orquestación.
- `AppEntryController`: decisión pura (`NeedsWizard`/`NeedsPassphrase`/`ReadyForBiometricGate`).
- `AppUnlockController`: orquesta el flujo completo de login (passphrase → biometría → DB_KEY → sync level_app/level_db), sin tocar bytes sensibles directamente.
- `WizardController`: orquesta la creación completa de DB_KEY + identidad + persistencia, siguiendo el orden acordado (DB_KEY y DB primero, luego identidad usando la DB ya abierta).
- `PassphraseValidator`: 12 caracteres mínimo, 4/4 grupos obligatorios.
- `OnboardingWizardScreen`, `LoginScreen`, `MainActivity`: UI Compose funcional end-to-end (placeholders visuales, lógica completa).

**`app/ime`**:

- `SecureInputMethodService` engancha el botón crypto a `AppEntryController.evaluateEntry()`: si no hay `level_app`, lanza `MainActivity` (`FLAG_ACTIVITY_NEW_TASK`, minimiza el host automáticamente). El botón Main App lanza `MainActivity` directo.
- Caso "ya existe `level_app`" (gate biométrico + swap a `CryptoPanelView`) queda como callback vacío, pendiente para la siguiente sesión.

**`app/panel`**:

- `CryptoPanelController` actualizado al nuevo `SessionVault.withDbKey` — recibe `level: SecurityLevel` y deriva una key fresca solo para High (`freshKeyForHighOrNull`), reutilizando la cacheada en Low/Medium.

**Validado en dispositivo**: flujo completo wizard → generación de DB_KEY/identidad/DB → pantalla de bienvenida, sin crashes tras corregir wrapping keys obsoletas (requiere reinstalación limpia al cambiar `requireUserAuthentication` de una key ya existente en Keystore).

### Pendiente (orden sugerido para la siguiente sesión)

1. Sistema de cierre/bloqueo: enganchar `SessionVault.invalidate()` a los triggers reales (minimizar, salir, bloquear dispositivo, ventana flotante, pérdida de foco, `registerHost`).
2. Gate biométrico + swap a `CryptoPanelView` para el caso "ya existe `level_app`" en el IME.
3. Mejoras de UI/UX del wizard y pantallas de sesión (hoy son placeholders funcionales).
4. `CryptoPanelView` (Compose) — las 3 variantes de estado (Init/NONE, Init/UNKNOWN_SENDER, Reply).
5. Pantalla de contactos en Main App (proyección liviana nombre + ratchetMode).
6. Auto-envío tras insertar en el panel cripto (`IME_ACTION_SEND`, best-effort).
7. Validación de checkpoint en dos dispositivos físicos con el flujo de sesión completo.

## 14. Pendientes generales del proyecto (backlog, no bloqueantes)

- Handshake asíncrono (`PendingHandshake`, sección 5).
- Modos de ratchet "sin ratchet" y "ratchet completo" (Double Ratchet real).
- Modo pánico (`core-panic`).
- Rotación del par de identidad raíz.
- Minimización fina de memoria en niveles Medium/High.
- Restricción de accesibilidad en el input del panel cripto — requisito duro para `CryptoPanelView`.
- Verificación de root (mínima, no bloqueante).
- Fork de AOSP LatinIME — evaluar solo si el producto lo justifica.
