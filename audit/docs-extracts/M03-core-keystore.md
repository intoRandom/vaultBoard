# Extracto de documentación — M03 core-keystore
Fuente: §4.1 (Dos secretos, dos protecciones) y §7 (Wizard). Tratar como hipótesis a verificar contra el código.

## §4.1 · Dos secretos, dos protecciones equivalentes

| Secreto                                | Capa 1 (Keystore)                                                          | Capa 2 (passphrase)                                 |
| -------------------------------------- | -------------------------------------------------------------------------- | --------------------------------------------------- |
| **DB_KEY** (simétrica, abre SQLCipher) | Wrapping key con `setUserAuthenticationRequired(true)` — exige biometría   | `PassphraseEnvelopeCipher` con Argon2id(passphrase) |
| **Identity private key** (X25519)      | Wrapping key **sin** auth requerida — vive dentro de la DB ya desbloqueada | `PassphraseEnvelopeCipher` con Argon2id(passphrase) |

Regla de diseño: **la biometría solo protege el DB_KEY**. La identity private key, una vez dentro de la DB, solo requiere passphrase. En LOW, la passphrase es `""` — mismo código, sin caso especial.

## §7 · Wizard de configuración inicial

Vive únicamente en Main App. Verifica biometría disponible, permite elegir nivel de seguridad, corre `SecurityAuthBlock(SETUP_NEW)`, genera DB_KEY e identidad X25519 con doble envoltura (Keystore + passphrase), y puebla `SessionVault`/`MainAppData` en el mismo flujo.

`IdentityKeystoreWrapper.ensureFreshWrappingKey()` limpia cualquier alias de Keystore huérfano antes de generar uno nuevo — solo se invoca en el wizard, nunca en login.

## §9 · Módulos relacionados (referencia)
- `core-keystore/`: IdentityKeystoreWrapper, BiometricUnlock