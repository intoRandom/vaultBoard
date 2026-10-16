# Auditoría de código — Secure Keyboard

Auditoría **solo estática** (sin dispositivo). Se ejecuta **módulo por módulo** para no cargar todo el código en un prompt.

## Flujo por módulo (3 sesiones nuevas, en este orden)
| Pasada | Prompt | Entrada | Salida |
|---|---|---|---|
| 1. Auditar | `prompts/pass1-audit.md` | reglas + `modules/Mxx` + código del módulo + schemas previos | `findings/<mod>.md` (borrador) + `schemas/<mod>.graphql` (borrador) |
| 2. Refutar | `prompts/pass2-refute.md` | `findings/<mod>.md` + código citado | findings validados / descartados |
| 3. Cerrar | `prompts/pass3-close.md` | findings validados + schema borrador | `reports/<mod>.md` + schema final + `STATE.md` actualizado |

## Reglas de contexto
- Una sesión = un módulo = una pasada. Nunca cargar el repo completo.
- Cargar solo: `00-scope.md`, `02-secrets.md`, `03-agent-rules.md`, el `modules/Mxx` correspondiente, los extractos de doc que indique, y los **schemas** de módulos previos (no su código).
- Si un módulo supera ~25 archivos o ~3000 líneas, dividirlo en sub-sesiones (`Mxx-a`, `Mxx-b`) y generar un schema por parte.
- La integración (M12) trabaja **solo con schemas**; abre código únicamente en los `archivo:línea` que el schema referencia.

## Orden
M01 core-format → M02 core-crypto → M03 core-keystore → M04 core-storage → M05 core-panic → M06 app-session → M07 app-ui → M08 app-panel → M09 app-ime → M10 app-qr → M11 app-build → M12 integración → M13 informe final.

## Arranque
1. Pega la documentación en `01-docs.md` y divídela en `docs-extracts/` según `docs-extracts/README.md`.
2. Fija el commit auditado en `STATE.md`.
3. Abre sesión nueva y ejecuta `prompts/pass1-audit.md` con `M01`.

## Estructura
```
audit/
  README.md  STATE.md  00-scope.md  01-docs.md  02-secrets.md  03-agent-rules.md
  templates/   finding.md  module-report.md  schema-conventions.md
  prompts/     pass1-audit.md  pass2-refute.md  pass3-close.md
  modules/     M01..M13 (checklists + contexto a cargar)
  docs-extracts/  secciones de la doc por módulo
  findings/  reports/  schemas/   (salidas)
```
