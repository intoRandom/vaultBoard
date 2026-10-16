# Extracto de documentación — M12 integración
Fuente: §1, §10 (completa) y §11. Tratar como hipótesis a verificar contra el código y los schemas.

## §1 · Resumen

Teclado Android nativo orientado a privacidad, que funciona como una capa de cifrado sobre cualquier aplicación de mensajería (WhatsApp, Telegram, SMS, etc.). El teclado inserta texto directamente en la app activa sin depender de sus APIs. La aplicación no requiere Internet: cualquier medio de mensajería actúa únicamente como transporte del ciphertext.

**Enfoque del proyecto**: privacidad del contenido, no anonimato del transporte. Se asume que el medio de mensajería ya revela quién habla con quién frente a un observador externo; el objetivo es que el contenido sea indescifrable para cualquiera excepto el destinatario.

**Regla de diseño fundamental**: los dos frontends de la app — Main App (Activity) e IME (Service, teclado + panel cripto) — nunca conviven activos a la vez. Cada uno se registra como "host" ante `SessionVault`; cualquier cambio de host (incluyendo alternar entre Main App e IME) invalida la sesión activa del lado contrario.

## §10 · Seguridad — mecanismos y remediaciones

| Área                           | Mecanismo                                                        | Remediación / detalle                                                                                                                                                  |
| ------------------------------ | ---------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| DB_KEY                         | Keystore (biometría) + `PassphraseEnvelopeCipher` (passphrase)   | Doble capa; sin passphrase correcta, AEAD falla antes de llegar a Keystore                                                                                             |
| Identity private key           | Keystore (sin auth) + `PassphraseEnvelopeCipher` (passphrase)    | Misma doble capa que DB_KEY                                                                                                                                            |
| Storage de contactos/identidad | SQLCipher (AES)                                                  | Gateado por DB_KEY                                                                                                                                                     |
| Sesión compartida              | `SessionVault` único, timers `AlarmManager`                      | Invalidación proactiva sin servicios corriendo en background                                                                                                           |
| Mensajería                     | X25519 + ratchet simétrico + AES-GCM                             | Forward secrecy hacia atrás únicamente; nonce aleatorio por mensaje, sin dependencia de contador sincronizado                                                          |
| DB abierta transitoriamente    | `SecureDatabase.open()`/`.close()` dentro de cada `withDbKey`    | Ningún componente (EntryController, MainDataController, CryptoPanelController) retiene DAOs ni conexión más allá de la operación autenticada — crítico para nivel High |
| Clipboard                      | Solo ciphertext lo toca; lectura fresca sin listener persistente | El plaintext descifrado nunca pasa por el clipboard del sistema; se limpia al Salir/Responder                                                                          |
| Pantalla                       | `FLAG_SECURE`                                                    | Validado sobre el overlay del IME                                                                                                                                      |
| Backups                        | `allowBackup=false`                                              | Sin export de claves de Keystore a backups en la nube                                                                                                                  |
| Modo pánico                    | UI placeholder (botón deshabilitado)                             | Sin lógica implementada                                                                                                                                                |
| Root/instrumentación runtime   | Verificación mínima (no bloqueante)                              | Pendiente                                                                                                                                                              |
| Passphrase brute-force         | KDF lenta (Argon2id)                                             | Sin oráculo de verificación                                                                                                                                            |
| Accesibilidad (panel cripto)   | Sin soporte a `AccessibilityService` de terceros                 | Pendiente, requisito duro antes de dar el panel por completo                                                                                                           |
| Bloqueo real de pantalla       | BroadcastReceiver de `ACTION_SCREEN_OFF`                         | Invalida sesión independientemente del frontend activo                                                                                                                 |
| Permiso de cámara              | Solicitado en runtime vía `CameraPermissionGate`                 | Requerido antes de mostrar la vista previa de escaneo QR                                                                                                               |

## §11 · Estado actual del proyecto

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