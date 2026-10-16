# M02 · core-crypto
**Prefijo:** CRY · **Rutas:** `core-crypto/src/**`, `core-crypto/build.gradle.kts`
**Contexto:** `schemas/core-format.graphql` · **Doc:** `docs-extracts/M02-core-crypto.md`
**Revisión humana obligatoria tras la pasada 2.**

## Checklist
- CRY-01 AES-GCM: `AES/GCM/NoPadding`, tag 128 bits, nonce 12 bytes de `SecureRandom`, sin reutilización; tamaños de clave validados.
- CRY-02 **AAD**: ¿header y routing tag se autentican? ¿se ata contexto (public keys, rol)?
- CRY-03 Fallo de autenticación: excepción sin plaintext parcial; sin diferenciación de errores explotable.
- CRY-04 HKDF: conforme a RFC 5869, salt/info/longitud de salida, **labels distintos** por propósito (`routing`, message key, chain key, chain_key_0).
- CRY-05 Derivación `chain_key_0` send/receive: atada a ambas public keys en orden canónico; rol iniciador/secundador; sin reflexión (A→A).
- CRY-06 Secreto raíz: ¿solo X25519 estático-estático? ¿hay efímeras? (impacto en T4).
- CRY-07 `SymmetricRatchet.advance()`: chain→message key con labels distintos; avance no destructivo hasta autenticar; thread-safety.
- CRY-08 `currentChainKey()`: ¿copia o referencia mutable? aliasing de `ByteArray`.
- CRY-09 Sin skipped keys: comportamiento ante counter ≠ esperado; DoS por avanzar N pasos; overflow de counter.
- CRY-10 `RoutingTag`: label, 8 bytes (colisiones entre contactos), comparación en tiempo constante.
- CRY-11 X25519: longitud 32, clamping, rechazo de shared secret todo ceros / puntos de bajo orden.
- CRY-12 `Fingerprint`: SHA-256 truncado 16 B, formato, comparabilidad por humano.
- CRY-13 Zeroización en éxito y excepción (`try/finally`); copias intermedias no limpiadas; secretos devueltos sin contrato de limpieza.
- CRY-14 Aleatoriedad: solo `SecureRandom`; buscar `java.util.Random`, `kotlin.random`, `currentTimeMillis`, `nanoTime` como entropía.
- CRY-15 Comparaciones de secretos/tags con `==`/`contentEquals` en lugar de `MessageDigest.isEqual`.
- CRY-16 Proveedores y librerías (JCA/BouncyCastle/Tink), versiones, algoritmos deprecados.
- CRY-17 Mensajes de excepción/logs con material sensible.
- CRY-18 Forward secrecy: ¿se destruyen chain/message keys previas? ¿referencias retenidas?

## Schema debe incluir
`AeadCipher`, `Hkdf`, `SymmetricRatchet`, `RoutingTag`, `Fingerprint`, wrapper X25519; `@secret`, `@zeroizes`, `@throws`, `@contract(callerMust)` (p.ej. AAD, zeroización del retorno).
