# M03 · core-keystore
**Prefijo:** KS · **Rutas:** `core-keystore/src/**`, gradle
**Contexto:** `schemas/core-crypto.graphql` · **Doc:** `docs-extracts/M03-core-keystore.md`
**Revisión humana obligatoria tras la pasada 2.**

## Checklist
- KS-01 `KeyGenParameterSpec` de la wrapping key de DB_KEY: `setUserAuthenticationRequired(true)`, validez por uso (timeout 0 / `CryptoObject`) o ventana, algoritmo/modo/padding.
- KS-02 `setInvalidatedByBiometricEnrollment(true)` en la clave de DB_KEY.
- KS-03 `setIsStrongBoxBacked` con fallback explícito y no silencioso.
- KS-04 Wrapping key de identidad (sin auth): propósito y límites; no reutilizar alias entre claves.
- KS-05 `BiometricUnlock`: `BIOMETRIC_STRONG` sin `DEVICE_CREDENTIAL`; uso de `CryptoObject` (no solo callback de éxito).
- KS-06 Manejo de `KeyPermanentlyInvalidatedException`, `UserNotAuthenticatedException`, cancelación; falla cerrado.
- KS-07 `ensureFreshWrappingKey()`: borrado de alias huérfanos, condiciones de carrera, no invocable desde login.
- KS-08 IV/nonce en wrap/unwrap: aleatorio, no reutilizado, almacenado junto al blob.
- KS-09 Fallbacks que degraden seguridad en silencio (clave software, catch que continúa).
- KS-10 Secretos en memoria (clave desenvuelta): zeroización y contrato del retorno.
- KS-11 Logs/excepciones con datos sensibles.
- KS-12 Dependencia de `Activity`/contexto: fuga de referencias, hilo de ejecución del prompt.

## Schema debe incluir
`IdentityKeystoreWrapper`, `BiometricUnlock`, parámetros de spec como constantes/campos, `@requires(auth: ["BIOMETRIC"])`, `@throws`, `@secret(id:"S1"|"S2"|"S9")`.
