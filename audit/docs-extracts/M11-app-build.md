# Extracto de documentación — M11 app-build
Fuente: §9 y filas de §10 (backups, root, cámara). Tratar como hipótesis a verificar contra el código.

## §9 · Estructura del proyecto (módulos Gradle)

```
secure-keyboard/
├── app/
│   ├── ime/           # SecureInputMethodService, KeyboardView, CryptoPanelHost,
│   │                    ComposeIMEOwners
│   ├── panel/         # ClipboardAccess, SystemClipboardAccess, ClipboardHistory,
│   │                    SystemClipboardWatcher, ClipboardInspector, CryptoPanelState,
│   │                    CryptoPanelController, TextInserter, InputConnectionTextInserter
│   ├── session/       # SecureKeyboardApplication, SessionVault, SessionGuard,
│   │                    SessionTimeoutReceiver, EntryController, MainAppData,
│   │                    MainDataController, SecurityUpdateController, WizardController,
│   │                    PassphraseValidator, LoginScreen, ChangeSecurityScreen,
│   │                    AboutScreen, SettingsScreen, ContactsScreen, DeleteContactScreen,
│   │                    MainActivity, BiometricGateActivity, BiometricGateChannel,
│   │                    BiometricAvailability, SecurityLevelStore, SecurityLevel
│   ├── ui/components/ # MenuScreen, SecurityAuthBlock, PassphraseField, BottomNavBar
│   ├── ui/qr/         # CreateQrScreen, ScanQrScreen, CameraPermissionGate,
│   │                    HandshakeCompletionController, QrCodeGenerator, QrCodeReader,
│   │                    QrImagePicker, QrScanScreen
│   ├── ui/theme/      # SecureKeyboardTheme
│   └── test/          # StorageTestActivity, CryptoTestActivity
├── core-crypto/       # X25519, SymmetricRatchet, HKDF, AeadCipher, RoutingTag, Fingerprint
├── core-keystore/     # IdentityKeystoreWrapper, BiometricUnlock
├── core-storage/      # SecureDatabase (Room+SQLCipher), DbKeyProvider, IdentityKeyProvider,
│   │                    PassphraseEnvelopeCipher, AuthenticatedStorageAccess, entidades + DAOs
│   │                    (ContactDao, RatchetStateDao, IdentityDao, AppSettingsDao)
├── core-format/       # QrPayload, Sk1Header, Sk1Message, Base64Codec
└── core-panic/        # Placeholder, sin implementar
```

## §10 · Filas de seguridad

| Área                         | Mecanismo                                        | Remediación / detalle                               |
| ---------------------------- | ------------------------------------------------ | --------------------------------------------------- |
| Backups                      | `allowBackup=false`                              | Sin export de claves de Keystore a backups en la nube |
| Root/instrumentación runtime | Verificación mínima (no bloqueante)              | Pendiente                                           |
| Permiso de cámara            | Solicitado en runtime vía `CameraPermissionGate` | Requerido antes de mostrar la vista previa de escaneo QR |

## §11 · Pendientes relacionados
- 3. **Estrategia de migración Room real**: no aplica todavía, proyecto sigue en desarrollo con reinstalación limpia.
- 5. **Runtime permission `WRITE_EXTERNAL_STORAGE`** para Download en API 26-28 — declarado en manifest, nunca solicitado en runtime (no bloqueante, `MediaStore` cubre API 29+).

## §12 · Backlog relacionado
- Verificación de root (mínima, no bloqueante).
- Fork de AOSP LatinIME — evaluar solo si el producto lo justifica.