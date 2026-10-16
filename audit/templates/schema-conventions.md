# Convenciones del schema derivado (GraphQL-like SDL)

Objetivo: representación **compacta** del módulo (≈ ≤250 líneas) que sirva de contexto en auditorías posteriores sin cargar el código. Solo firmas y metadatos.

## Mapeo Kotlin → SDL
| Kotlin | SDL |
|---|---|
| `class` / `data class` / `object` | `type` (añadir `@singleton` para `object`) |
| `interface` | `interface` |
| `enum class` | `enum` |
| `sealed class/interface` | `union` + un `type` por subtipo |
| función / método | campo con argumentos dentro del `type` |
| `suspend fun` | `@async` |
| `val/var` no nulo / nulo | `T!` / `T` |
| `ByteArray` / `Long` / `Int` | `Bytes` / `Int64` / `Int` |
| `Flow<T>` / `StateFlow<T>` | `Stream<T>` |
| constante relevante | `type Constants { NAME: Int = 12 }` |
| visibilidad no pública | `@internal` |

Nombres calificados: `core-crypto.AeadCipher`. Una declaración por elemento; sin cuerpos.

## Directivas (prólogo común a todos los schemas)
```graphql
scalar Bytes
scalar Int64
scalar Stream

directive @file(path: String!, line: Int!) on OBJECT | INTERFACE | ENUM | FIELD_DEFINITION
directive @internal on OBJECT | FIELD_DEFINITION
directive @singleton on OBJECT
directive @async on FIELD_DEFINITION
directive @throws(types: [String!]!) on FIELD_DEFINITION
directive @secret(id: String!) on FIELD_DEFINITION | ARGUMENT_DEFINITION   # S1..S10
directive @zeroizes(paths: [String!]!) on FIELD_DEFINITION   # SUCCESS|ERROR: en qué caminos limpia
directive @requires(auth: [String!]!) on FIELD_DEFINITION    # BIOMETRIC|PASSPHRASE|SESSION|HOST
directive @calls(targets: [String!]!) on FIELD_DEFINITION    # solo llamadas cruzadas de módulo o sensibles
directive @sink(kind: String!) on FIELD_DEFINITION           # LOG|INTENT|BUNDLE|DISK|DATASTORE|CLIPBOARD|UI|HOST_INPUT
directive @untrusted(source: String!) on FIELD_DEFINITION | ARGUMENT_DEFINITION   # CLIPBOARD|QR|HOST_PACKAGE|IMAGE
directive @mutates(state: String!) on FIELD_DEFINITION
directive @contract(callerMust: String!) on FIELD_DEFINITION # obligaciones para quien llama
directive @finding(ids: [String!]!) on OBJECT | FIELD_DEFINITION   # se añade en pasada 3
directive @unverified(reason: String!) on OBJECT | FIELD_DEFINITION
```

## Ejemplo
```graphql
# module: core-crypto | commit: abc123 | generated: 2026-10-16
type AeadCipher @file(path: "core-crypto/.../AeadCipher.kt", line: 12) {
  encrypt(key: Bytes! @secret(id: "S5"), plaintext: Bytes! @secret(id: "S6"), aad: Bytes): Bytes!
    @zeroizes(paths: ["SUCCESS"])
    @contract(callerMust: "pasar aad = header||routingTag")
    @finding(ids: ["CRY-003"])
  decrypt(key: Bytes! @secret(id: "S5"), payload: Bytes! @untrusted(source: "CLIPBOARD"), aad: Bytes): Bytes!
    @throws(types: ["AEADBadTagException"])
}
```

## Reglas
- Anotar solo lo observado en código; lo dudoso → `@unverified`.
- `@calls` solo para dependencias hacia otros módulos o hacia secretos; no mapear todo el grafo.
- Las clases con `ByteArray` en `data class` se marcan con `@finding` si `equals/toString` son problemáticos.
- Módulos `app-*`: incluir también los componentes Android declarados (Activity/Service/Receiver) como `type` con `@exported: Boolean` como campo.
