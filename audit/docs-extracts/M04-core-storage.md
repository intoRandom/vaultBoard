# Extracto de documentación — M04 core-storage
Fuente: §4.1, §4.3 y filas de §10 (DB_KEY, identidad, storage, DB abierta transitoriamente, passphrase brute-force). Tratar como hipótesis a verificar contra el código.

## §4.1 · Dos secretos, dos protecciones equivalentes

| Secreto                                | Capa 1 (Keystore)                                                          | Capa 2 (passphrase)                                 |
| -------------------------------------- | -------------------------------------------------------------------------- | --------------------------------------------------- |
| **DB_KEY** (simétrica, abre SQLCipher) | Wrapping key con `setUserAuthenticationRequired(true)` — exige biometría   | `PassphraseEnvelopeCipher` con Argon2id(passphrase) |
| **Identity private key** (X25519)      | Wrapping key **sin** auth requerida — vive dentro de la DB ya desbloqueada | `PassphraseEnvelopeCipher` con Argon2id(passphrase) |

Regla de diseño: **la biometría solo protege el DB_KEY**. La identity private key, una vez dentro de la DB, solo requiere passphrase. En LOW, la passphrase es `""` — mismo código, sin caso especial.

## §4.3 · `level_app` vs `level_db`

`level_app` (DataStore, decide qué UI mostrar) y `level_db` (columna en `app_settings`, fuente de verdad). Tras cada desbloqueo exitoso se sincronizan (self-healing).

## §10 · Filas relevantes de la tabla de seguridad

| Área                           | Mecanismo                                                        | Remediación / detalle                                                                                                                                                  |
| ------------------------------ | ---------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| DB_KEY                         | Keystore (biometría) + `PassphraseEnvelopeCipher` (passphrase)   | Doble capa; sin passphrase correcta, AEAD falla antes de llegar a Keystore                                                                                             |
| Identity private key           | Keystore (sin auth) + `PassphraseEnvelopeCipher` (passphrase)    | Misma doble capa que DB_KEY                                                                                                                                            |
| Storage de contactos/identidad | SQLCipher (AES)                                                  | Gateado por DB_KEY                                                                                                                                                     |
| DB abierta transitoriamente    | `SecureDatabase.open()`/`.close()` dentro de cada `withDbKey`    | Ningún componente (EntryController, MainDataController, CryptoPanelController) retiene DAOs ni conexión más allá de la operación autenticada — crítico para nivel High |
| Passphrase brute-force         | KDF lenta (Argon2id)                                             | Sin oráculo de verificación                                                                                                                                            |

## §9 · Módulos relacionados (referencia)
- `core-storage/`: SecureDatabase (Room+SQLCipher), DbKeyProvider, IdentityKeyProvider, PassphraseEnvelopeCipher, AuthenticatedStorageAccess, entidades + DAOs (ContactDao, RatchetStateDao, IdentityDao, AppSettingsDao)