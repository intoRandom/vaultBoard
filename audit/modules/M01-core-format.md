# M01 · core-format
**Prefijo:** FMT · **Rutas:** `core-format/src/**` (main + test), `core-format/build.gradle.kts`
**Contexto:** ninguno · **Doc:** `docs-extracts/M01-core-format.md`
**Superficie:** parsing de input no confiable (T2).

## Checklist
- FMT-01 `Sk1Message.parse` nunca lanza ante input arbitrario (Base64 inválido, vacío, enorme, caracteres Unicode, `:` extra/faltantes).
- FMT-02 Límite de longitud total y por segmento **antes** de decodificar (DoS por memoria).
- FMT-03 Split por `:` sin ambigüedad; exactamente 4 segmentos; prefijo `SK1` exacto.
- FMT-04 `Sk1Header`: tamaño exacto 10; validación de `version` y `ratchetMode`; endianness; `counter` negativo.
- FMT-05 Base64 URL-safe sin padding consistente; rechazo de no canónicos (padding, whitespace, mezcla de alfabeto, bits sobrantes).
- FMT-06 Payload mínimo validado (nonce 12 + tag 16) antes de pasar a AEAD.
- FMT-07 `build()` valida entradas y garantiza que ningún segmento introduce `:`.
- FMT-08 `QrPayload` (Init/Response): tipos, campos obligatorios, tamaños de clave (32), versión, campos extra, tamaño máximo.
- FMT-09 `QrPayload` no serializa material secreto.
- FMT-10 `data class` con `ByteArray`: `equals/hashCode` por referencia, `toString` que filtra bytes.
- FMT-11 `Base64Codec`: API usada (`android.util` vs `java.util`) y diferencias de tolerancia.
- FMT-12 Metadata en claro (routing tag, counter, ratchetMode): documentar linkability (Info).
- FMT-13 Dependencias del módulo y cualquier uso de Android innecesario.

## Schema debe incluir
`Sk1Header`, `Sk1Message`, `QrPayload` (+ subtipos), `Base64Codec`, constantes de tamaño/versión, `@untrusted` en `parse`.
