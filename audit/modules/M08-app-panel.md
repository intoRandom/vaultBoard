# M08 · app-panel (lógica del panel cripto)
**Prefijo:** PAN · **Rutas:** `app/**/panel/**`
**Contexto:** schemas `core-format`, `core-crypto`, `core-storage`, `app-session` · **Doc:** `docs-extracts/M08-app-panel.md`

## Checklist
- PAN-01 Contradicción: `ClipboardHistory` / `SystemClipboardWatcher` vs "sin listener persistente"; dónde se registra/desregistra el listener.
- PAN-02 Qué entra al historial del clipboard (ciphertext vs plaintext vs passphrase); persistencia; límite de 4.
- PAN-03 Flag `EXTRA_IS_SENSITIVE` al escribir al clipboard; limpieza en `onReply/onExit` (`clearPrimaryClip`, versiones de API).
- PAN-04 `ClipboardInspector`: primera línea no vacía, límites de tamaño, `Sk1Message.parse` sobre input T2.
- PAN-05 Matching por routing tag: comparación en tiempo constante; colisiones entre contactos; qué ocurre con múltiples matches.
- PAN-06 `inspectClipboard`: orden **autenticar AEAD → persistir ratchet**; no avanzar `chainKeyReceive` si falla; replay/duplicado/desorden.
- PAN-07 Misma transacción para detección + descifrado + persistencia (coherencia con ST-10).
- PAN-08 `onEncryptAndSend`: AAD pasado, avance de `chainKeySend` atómico, fallo tras inserción (¿se avanzó sin enviar?).
- PAN-09 Pendiente conocido en High (`freshDbKeyForHigh = null`): ruta de fallo cerrada; no cae a key cacheada ni a vacío.
- PAN-10 Zeroización de plaintext/keys en `CryptoPanelState` y controlador; `Reply(contact, plaintext)` como `String` inmutable.
- PAN-11 `TextInserter`/`InputConnectionTextInserter`: `commitText` + `"\n"`; inyección de caracteres de control; inserción en campo equivocado.
- PAN-12 `ClipboardAccess`: permisos, lectura en segundo plano, uso de `ClipDescription` y MIME.
- PAN-13 Errores: excepciones con ciphertext/plaintext; logs.
- PAN-14 Estado `Loading` y cancelación: efectos tras cierre del panel.

## Schema debe incluir
`CryptoPanelController`, `ClipboardInspector`, `CryptoPanelState` (union), `ClipboardAccess`, `TextInserter`; `@untrusted(source:"CLIPBOARD")`, `@sink(kind:"HOST_INPUT")`, `@mutates`, `@contract`.
