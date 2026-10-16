# M10 · app-qr (handshake y QR)
**Prefijo:** QR · **Rutas:** `app/**/ui/qr/**`
**Contexto:** schemas `core-format`, `core-crypto`, `core-storage`, `app-session` · **Doc:** `docs-extracts/M10-app-qr.md`

## Checklist
- QR-01 Correspondencia `Response` ↔ `Init` sin `PendingHandshake`: cómo se liga la respuesta a la invitación propia; replay de QR; reutilización.
- QR-02 Contenido de `Init` y `Response`: qué viaja en claro; ¿hay material secreto?; autenticidad (firma/MAC) del payload.
- QR-03 Verificación de fingerprint: obligatoria u omitible; MITM si el QR viaja por mensajería.
- QR-04 `HandshakeCompletionController`: desenvolver identity key, derivar shared secret, persistir `ContactEntity`+`RatchetStateEntity` en una transacción; zeroización S2/S7; coherencia con CRY-05.
- QR-05 Duplicados: mismo contacto/clave ya existente; nombre/clave vacíos; límites.
- QR-06 `QrCodeReader`/`QrImagePicker`: parsing de imagen no confiable (tamaño, decodificación, OOM), manejo de URI (`content://`), permisos temporales.
- QR-07 Validación de `QrPayload` en el borde (tamaños, versión) y manejo de excepción.
- QR-08 `QrCodeGenerator` y guardado en Downloads: contenido (solo público), nombre, `MediaStore`, `WRITE_EXTERNAL_STORAGE` API 26-28.
- QR-09 `CameraPermissionGate`: permiso antes de preview; manejo de denegación permanente; `QrScanScreen` vs `ScanQrScreen` (duplicados/código muerto).
- QR-10 Dependencia de escaneo (ZXing/ML Kit): red, Play Services, versión.
- QR-11 Estado Compose con material criptográfico; `Bundle`/`rememberSaveable`.
- QR-12 Logs/`Toast` con payloads.

## Schema debe incluir
Pantallas y controlador con `@untrusted(source:"QR"|"IMAGE")`, `@sink(kind:"DISK")` para exportación, `@requires`, `@secret`, `@contract`.
