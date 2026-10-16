# M11 · app-build (manifest, gradle y dependencias)
**Prefijo:** BLD · **Rutas:** `app/src/*/AndroidManifest.xml`, `**/build.gradle.kts`, `settings.gradle.kts`, `libs.versions.toml`, `proguard-*.pro`, `res/xml/*` (backup/network), source sets debug/release
**Contexto:** ninguno (el schema de este módulo lista componentes y permisos) · **Doc:** `docs-extracts/M11-app-build.md`

## Checklist
- BLD-01 Componentes exportados (`activity/service/receiver/provider`) y `intent-filter`; permisos de protección (`BIND_INPUT_METHOD`).
- BLD-02 Permisos: sin `INTERNET`; `CAMERA`, `WRITE_EXTERNAL_STORAGE` con `maxSdkVersion`; permisos sobrantes.
- BLD-03 `allowBackup=false` + `dataExtractionRules` + `fullBackupContent` (Android 12+).
- BLD-04 `debuggable`, `usesCleartextTraffic`, `networkSecurityConfig`, `testOnly`.
- BLD-05 `StorageTestActivity`/`CryptoTestActivity`: solo en source set `debug`; ausentes en release (manifest merge).
- BLD-06 R8/ProGuard: `isMinifyEnabled`, `isShrinkResources`, reglas `-keep` amplias, `-assumenosideeffects` de `Log`.
- BLD-07 Logs: `Log.*`, `println`, `printStackTrace`, `Timber` en release con datos sensibles (grep global).
- BLD-08 Firma/`signingConfigs` con credenciales en el repo; `local.properties`, keystores en VCS.
- BLD-09 Dependencias: versiones fijas vs dinámicas (`+`), repos usados, verificación (`gradle/verification-metadata.xml`), CVEs en SQLCipher, Argon2, ZXing/ML Kit, Compose, AndroidX.
- BLD-10 `minSdk/targetSdk`, `compileSdk`; APIs deprecadas relevantes (clipboard, alarmas).
- BLD-11 `exportSchema` y artefactos Room en el repo; `META-INF`/recursos con secretos.
- BLD-12 Plugins Gradle y scripts con ejecución externa.

## Schema debe incluir
`type Component { name, kind, exported, permission, actions }`, lista de permisos, dependencias con versión, flags de build por variante.
