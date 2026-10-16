# Estado de la auditoría
Commit auditado: `<hash>`  | Fecha inicio: `<fecha>`

Estados: `pendiente` · `p1` · `p2` · `cerrado`

| Mod | Nombre | Estado | Report | Schema | Schemas a cargar (contexto) |
|---|---|---|---|---|---|
| M01 | core-format | pendiente | reports/core-format.md | schemas/core-format.graphql | — |
| M02 | core-crypto | pendiente | reports/core-crypto.md | schemas/core-crypto.graphql | core-format |
| M03 | core-keystore | pendiente | reports/core-keystore.md | schemas/core-keystore.graphql | core-crypto |
| M04 | core-storage | pendiente | reports/core-storage.md | schemas/core-storage.graphql | core-crypto, core-keystore |
| M05 | core-panic | pendiente | reports/core-panic.md | schemas/core-panic.graphql | — |
| M06 | app-session | pendiente | reports/app-session.md | schemas/app-session.graphql | core-* (todos) |
| M07 | app-ui | pendiente | reports/app-ui.md | schemas/app-ui.graphql | app-session |
| M08 | app-panel | pendiente | reports/app-panel.md | schemas/app-panel.graphql | core-format, core-crypto, core-storage, app-session |
| M09 | app-ime | pendiente | reports/app-ime.md | schemas/app-ime.graphql | app-session, app-ui, app-panel |
| M10 | app-qr | pendiente | reports/app-qr.md | schemas/app-qr.graphql | core-format, core-crypto, core-storage, app-session |
| M11 | app-build | pendiente | reports/app-build.md | schemas/app-build.graphql | — |
| M12 | integración | pendiente | reports/integration.md | schemas/integration-flows.graphql | todos los schemas |
| M13 | informe final | pendiente | reports/FINAL.md | — | todos los reports |

## Preguntas abiertas heredadas (handoff)
<!-- Cada pasada 3 agrega aquí: [Mxx → Myy] pregunta/contrato que el módulo destino debe verificar -->
