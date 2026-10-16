# M12 · Integración (trabaja sobre schemas)
**Prefijo:** INT · **Contexto:** TODOS los `schemas/*.graphql` + `STATE.md` (handoffs) + `reports/*.md` (solo secciones §1, §6, §10)
**Código:** solo abrir `archivo:línea` citados en schemas para verificar un punto concreto. No leer módulos completos.
**Doc:** `docs-extracts/M12-integration.md`

## Sesiones (una por tarea, para no saturar contexto)
- **M12-a** Trazado del secreto S1 (DB_KEY) · **M12-b** S2 (identity key) · **M12-c** S3 (passphrase) · **M12-d** S4+S5 (chain/message keys) · **M12-e** S6 (plaintext) · **M12-f** S7+S8 (shared secret / KEK)
- **M12-g** Contratos de llamada · **M12-h** Fronteras de confianza · **M12-i** Doc vs código (sección 10) · **M12-j** Fail-closed y manejo de errores

## Checklist
- INT-01 **Source→sink** por secreto: seguir cada `@secret(id)` desde su origen hasta todos los consumidores; detectar sinks prohibidos (`@sink` LOG/INTENT/BUNDLE/DATASTORE/CLIPBOARD/UI) y retenciones sin `@zeroizes`.
- INT-02 **Contratos**: por cada `@contract(callerMust)`, comprobar los call sites en módulos app (AAD, zeroización, validación de retorno, orden autenticar→persistir).
- INT-03 **Fronteras de confianza**: todo `@untrusted` (CLIPBOARD, QR, HOST_PACKAGE, IMAGE) → ¿validado antes de llegar a crypto/DB?
- INT-04 **Consistencia de modelo**: High nunca cachea; Low/Medium cachea solo en `SessionVault`; `level_app` vs `level_db` coherente entre M04/M06/M08.
- INT-05 **Ratchet extremo a extremo**: handshake (M10) → persistencia (M04) → avance (M02) → uso en panel (M08); atomicidad, replay, desincronización, DoS.
- INT-06 **Invalidación de sesión**: triggers (timer, host, screen-off) cubren IME y Main App; efectos sobre flujos en vuelo (panel abierto, batch DB, prompt biométrico).
- INT-07 **Garantías de la sección 10**: cada fila de la tabla → `VERIFICADO | DESVIACIÓN | NO_VERIFICABLE` con referencia.
- INT-08 **Fail-closed**: buscar fallbacks permisivos entre módulos (catch que continúa, null que habilita rama sin auth, defaults inseguros).
- INT-09 **Superficie Android**: componentes exportados de M11 frente a lo que M06/M09 asumen (quién puede invocar qué).
- INT-10 **Handoffs**: cerrar cada pregunta abierta de `STATE.md` (resuelta/no resuelta, evidencia).

## Salida
- `reports/integration.md` (template module-report, con tablas de traza por secreto).
- `schemas/integration-flows.graphql`:
```graphql
type Flow { secret: String!, steps: [Step!]!, verdict: String!, findings: [String!] }
type Step { module: String!, element: String!, op: String!, file: String!, line: Int!, zeroized: Boolean, sink: String }
# Ejemplo: Flow(secret:"S1", steps:[{module:"core-storage", element:"DbKeyProvider.unwrap", op:"produce"}, {module:"app-session", element:"SessionVault.adoptUnlockedDbKey", op:"retain"} ...])
```
