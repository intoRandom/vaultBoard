# Extracto de documentación — M08 app-panel
Fuente: §5.1–5.4, §5.6 y fila de clipboard de §10. Tratar como hipótesis a verificar contra el código.

## §5.1 · Flujo general

El texto cifrado proviene de cualquier app de mensajería, sin acceso directo al input — el flujo es: **seleccionar texto → copiar → activar el teclado sobre un input activo → presionar el botón cripto**. El panel opera exclusivamente sobre el clipboard del sistema (lectura fresca, sin listener persistente, cada vez que se abre el panel — independiente del nivel de seguridad).

## §5.2 · Estados del panel (post-autenticación)

- **`Loading`**: se muestra mientras corre el batch de auth + lectura de clipboard + matcheo + descifrado, en cualquier nivel de seguridad.
- **Estado A — Iniciar** (`CryptoPanelState.Init(WarningType.NO_MESSAGE)`): clipboard vacío o sin formato SK1 válido. Select de contacto habilitado, input de mensaje, botón "Cifrar y enviar". Aviso no bloqueante.
- **Estado A'' — Remitente no verificado** (`CryptoPanelState.Init(WarningType.UNKNOWN_SENDER)`): el clipboard tiene un mensaje SK1 válido en formato pero el routing tag no matchea ningún contacto local. Mismo layout que Estado A, con aviso visible.
- **Estado B — Responder** (`CryptoPanelState.Reply(contact, plaintext)`): el routing tag matchea un contacto conocido; el mensaje ya viene descifrado en el mismo batch. Muestra nombre del contacto, mensaje en solo lectura, botones "Responder" y "Salir".
  - **Salir**: limpia el clipboard, cierra el panel.
  - **Responder**: limpia el clipboard, pasa al layout de Estado A con el select de contacto preseteado/bloqueado al contacto detectado.

## §5.3 · `ClipboardInspector` — matching puro

Objeto sin dependencias de Android ni DAOs — recibe contactos y un lookup de chain key ya cargados, decide el estado sin tocar DB. Toma la primera línea no vacía del clipboard, intenta `Sk1Message.parse()`, y prueba el routing tag esperado de cada contacto (derivado de su `chainKeyReceive` para modo symmetric) contra el tag del mensaje.

## §5.4 · `CryptoPanelController` — batch orquestador

Sigue el mismo patrón que `EntryController`/`MainDataController`: nunca mantiene DAOs ni conexión de DB como estado — abre y cierra `SecureDatabase` dentro de cada `withDbKey`, garantizando que High nunca retenga la key más allá de la operación.

```kotlin
class CryptoPanelController(
    context: Context,
    vault: SessionVault,
    clipboard: ClipboardAccess,
    textInserter: TextInserter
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

## §5.6 · Datos de contacto disponibles al panel

`MainDataController.data` (`StateFlow<MainAppData>`) expone `contacts: List<ContactSummary>` (`id`, `name`, `ratchetMode`), poblado en el mismo batch de autenticación (`EntryController.syncLevelAndLoadMainData`) — el panel lo usa directamente para el selector de contacto en Estado A, sin volver a tocar la DB para esa lista.

## §10 · Fila de seguridad

| Área      | Mecanismo                                                        | Remediación / detalle                                                                         |
| --------- | ---------------------------------------------------------------- | --------------------------------------------------------------------------------------------- |
| Clipboard | Solo ciphertext lo toca; lectura fresca sin listener persistente | El plaintext descifrado nunca pasa por el clipboard del sistema; se limpia al Salir/Responder |

## §2 · Feature relacionada
- Clipboard propio con historial (memoria + 4 entradas), sin listener persistente del sistema.