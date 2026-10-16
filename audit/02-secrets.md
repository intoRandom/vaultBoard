# Registro de secretos a rastrear

| ID | Secreto | Origen | Protección esperada | Sinks prohibidos |
|---|---|---|---|---|
| S1 | DB_KEY | Generada en wizard; envuelta Keystore(biometría)+Argon2id | Solo en `SessionVault`; zeroizada en High al terminar el flujo | Logs, Intent/Bundle, DataStore, estado Compose, `toString`, excepciones |
| S2 | Identity private key (X25519) | Wizard; envuelta Keystore(sin auth)+Argon2id, dentro de DB | Descifrada solo en el momento de uso; zeroizada | Igual que S1 |
| S3 | Passphrase (actual/nueva) | Entrada del usuario (UI o panel IME) | `CharArray`/`ByteArray` zeroizable; no en `String` persistente | Estado Compose/Service como `String`, `rememberSaveable`, logs, semantics |
| S4 | Chain keys (send/receive) | HKDF desde shared secret; persistidas en `RatchetStateEntity` | Solo dentro de DB cifrada; avance atómico | Logs, copias sin zeroizar |
| S5 | Message keys | Derivadas por paso de ratchet | Vida mínima; zeroizadas tras AEAD | Retención, caché |
| S6 | Plaintext de mensajes | Descifrado en panel / entrada de usuario | Solo UI del panel e inserción en host; nunca clipboard | Clipboard, logs, historial, semantics, `String` retenida |
| S7 | Shared secret X25519 | DH entre identidades | Zeroizar tras HKDF | Retención, logs |
| S8 | Clave derivada Argon2id (KEK) | Passphrase + salt | Zeroizar tras uso | Retención |
| S9 | Wrapping keys Keystore | `AndroidKeyStore` | No extraíbles | Fallback a clave software |
| S10 | Routing tag / counter / fingerprint | Derivados | No secretos; evaluar linkability y timing | Comparación no constante |

Cada módulo, al generar su schema, anota con `@secret(id: "S#")` los campos/argumentos/retornos que manejan estos secretos.
