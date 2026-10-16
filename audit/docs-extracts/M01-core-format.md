# Extracto de documentación — M01 core-format
Fuente: §3 (Formato de mensaje SK1) y §6 (Intercambio QR). Tratar como hipótesis a verificar contra el código.

## §3 · Formato de mensaje SK1 (`core-format`)

```
SK1:<routing-tag-b64>:<header-b64>:<payload-b64>
```

- **`Sk1Header`**: binario fijo, 10 bytes (`version: Byte`, `ratchetMode: Byte`, `counter: Long` big-endian).
- **`Sk1Message`**: `routingTag` + `header` + `payload` (`nonce` de 12 bytes + ciphertext AEAD concatenados). Segmentos en Base64 URL-safe sin padding.
- `Sk1Message.parse(text)` retorna `null` ante texto no-SK1 o malformado (Base64 inválido, header con tamaño incorrecto) — nunca lanza para input no reconocido.
- `Sk1Message.build(routingTag, header, payload)` arma el string completo listo para insertar.
- **Protección contra contaminación de input**: al insertar, `commitText(mensaje)` + `commitText("\n")`; al parsear, se toma el primer fragmento no vacío del clipboard antes de `parse()`.

## §6 · Intercambio QR — flujo unificado iniciador/secundador

Dos pantallas genéricas (`CreateQrScreen` / `ScanQrScreen`) en vez de pantallas por rol — el estado "iniciador o secundador" está codificado en el tipo de payload (`QrPayload.Init` vs `QrPayload.Response`).

`PendingHandshakeEntity`/DAO fueron eliminados por completo del código. El "flujo de retomar tras interrupción" depende de que el usuario conserve/reciba el QR por otro medio — no hay recordatorio ni estado visible de "invitación en curso" en la UI (backlog).

El escaneo por cámara solicita el permiso `CAMERA` en runtime (`CameraPermissionGate`) antes de mostrar la vista previa.

`HandshakeCompletionController` es el único orquestador de la mitad DB-touching del handshake — desenvuelve la identity private key, deriva shared secret, persiste `ContactEntity`+`RatchetStateEntity`, y devuelve `MainAppData` releída en la misma transacción.

## §9 · Módulos relacionados (referencia)
- `core-format/`: QrPayload, Sk1Header, Sk1Message, Base64Codec