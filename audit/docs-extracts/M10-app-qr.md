# Extracto de documentación — M10 app-qr
Fuente: §6. Tratar como hipótesis a verificar contra el código.

## §6 · Intercambio QR — flujo unificado iniciador/secundador

Dos pantallas genéricas (`CreateQrScreen` / `ScanQrScreen`) en vez de pantallas por rol — el estado "iniciador o secundador" está codificado en el tipo de payload (`QrPayload.Init` vs `QrPayload.Response`).

`PendingHandshakeEntity`/DAO fueron eliminados por completo del código. El "flujo de retomar tras interrupción" depende de que el usuario conserve/reciba el QR por otro medio — no hay recordatorio ni estado visible de "invitación en curso" en la UI (backlog).

El escaneo por cámara solicita el permiso `CAMERA` en runtime (`CameraPermissionGate`) antes de mostrar la vista previa.

`HandshakeCompletionController` es el único orquestador de la mitad DB-touching del handshake — desenvuelve la identity private key, deriva shared secret, persiste `ContactEntity`+`RatchetStateEntity`, y devuelve `MainAppData` releída en la misma transacción.

## §2 · Features relacionadas
- Intercambio de identidad vía QR (handshake iniciador/secundador), unificado en dos pantallas genéricas (Crear QR / Escanear QR).
- Contactos: identidad asociada a clave pública + fingerprint verificable. CRUD completo (crear vía handshake, listar, eliminar) con acciones críticas gateadas.
- Permiso de cámara solicitado en runtime (`CameraPermissionGate`) antes de escanear QR.
- Feedback de descarga de QR: `Toast` de éxito/error al guardar en Downloads.

## §9 · Módulos relacionados (referencia)
- `app/ui/qr/`: CreateQrScreen, ScanQrScreen, CameraPermissionGate, HandshakeCompletionController, QrCodeGenerator, QrCodeReader, QrImagePicker, QrScanScreen

## §10 · Fila de seguridad

| Área              | Mecanismo                                        | Remediación / detalle                                  |
| ----------------- | ------------------------------------------------ | ------------------------------------------------------ |
| Permiso de cámara | Solicitado en runtime vía `CameraPermissionGate` | Requerido antes de mostrar la vista previa de escaneo QR |

## §11 · Pendiente relacionado
- 5. **Runtime permission `WRITE_EXTERNAL_STORAGE`** para Download en API 26-28 — declarado en manifest, nunca solicitado en runtime (no bloqueante, `MediaStore` cubre API 29+).

## §12 · Backlog relacionado
- Handshake asíncrono robusto — sin recordatorio ni estado visible de "invitación en curso" en la UI.