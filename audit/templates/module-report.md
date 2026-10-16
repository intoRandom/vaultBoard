# Reporte — <módulo> (Mxx)
Commit: `<hash>` · Fecha: `<fecha>` · Sesiones: p1/p2/p3

## 1. Resumen
<3–6 líneas: estado de seguridad del módulo, riesgos principales>

| Crítica | Alta | Media | Baja | Info |
|---|---|---|---|---|
| n | n | n | n | n |

## 2. Inventario
| Archivo | Líneas | Revisado |
|---|---|---|

## 3. Cobertura del checklist
| Ítem | Estado | Hallazgos / evidencia |
|---|---|---|

## 4. Hallazgos validados
<incluir cada uno con templates/finding.md; ordenados por severidad>

## 5. Hallazgos descartados en p2
<ID + motivo>

## 6. Desviaciones documentación ↔ código
| Afirmación (doc §) | Realidad en código | Archivo:línea |
|---|---|---|

## 7. Hipótesis y puntos no verificables
<lo que requiere runtime u otro módulo>

## 8. Archivos NO revisados

## 9. Esquema derivado
Ver `schemas/<módulo>.graphql` (N tipos, M funciones, K anotaciones @finding).

## 10. Handoff a módulos siguientes
| Destino | Contrato / pregunta que debe verificar |
|---|---|
| Mxx | p.ej. "callers de `AeadCipher.encrypt` deben pasar AAD = header‖routingTag" |

## 11. Recomendaciones de remediación (prioridad)
1. …
