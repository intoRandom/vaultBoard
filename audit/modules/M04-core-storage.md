# M04 · core-storage
**Prefijo:** ST · **Rutas:** `core-storage/src/**`, schemas Room exportados, gradle
**Contexto:** `schemas/core-crypto.graphql`, `schemas/core-keystore.graphql` · **Doc:** `docs-extracts/M04-core-storage.md`
**Si >25 archivos:** dividir `M04-a` (envelope/providers) y `M04-b` (DB/entidades/DAOs).

## Checklist
- ST-01 `PassphraseEnvelopeCipher`: parámetros Argon2id (memoria, iteraciones, paralelismo, longitud), salt aleatorio por envoltura, versionado del formato.
- ST-02 Sin oráculo de verificación de passphrase distinguible (tiempos/errores/estructura).
- ST-03 Orden de capas en `DbKeyProvider` / `IdentityKeyProvider` (passphrase→AEAD antes de Keystore) y manejo de errores sin filtrar capa fallida.
- ST-04 `SecureDatabase`: apertura SQLCipher (derivación de clave, `PRAGMA`s, versión de cifrado); sin fallback a DB sin cifrar.
- ST-05 Archivos auxiliares: WAL/journal/shm, ubicación (`noBackupFilesDir`), permisos.
- ST-06 Entidades: qué columnas contienen secretos en claro vs envueltos; `level_db` y su integridad.
- ST-07 DAOs: queries con concatenación, `@RawQuery`, exposición de `Flow` de datos sensibles.
- ST-08 `fallbackToDestructiveMigration`, `exportSchema` (¿se publica el esquema?), versionado.
- ST-09 `AuthenticatedStorageAccess`: no saltable; no expone DAOs fuera de la operación.
- ST-10 Persistencia del ratchet: avance de chain+counter en **una transacción**; rollback ante fallo; orden respecto a autenticación AEAD.
- ST-11 Zeroización de DB_KEY / identity key en todos los caminos (incl. excepción).
- ST-12 Secretos en `toString`/`equals` de entidades; `ByteArray` en data classes.
- ST-13 Logs/excepciones con datos sensibles; `Log` de SQLCipher.
- ST-14 Dependencias: versiones SQLCipher, Room, Argon2 (CVEs conocidos).

## Schema debe incluir
Entidades (campos y tipo de protección), DAOs (firmas), `SecureDatabase`, providers, `PassphraseEnvelopeCipher`, constantes KDF, `@secret`, `@requires`, `@zeroizes`.
