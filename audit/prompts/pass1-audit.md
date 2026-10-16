# Pasada 1 — Auditar (sesión nueva)

```
Cargar: /audit/00-scope.md, /audit/02-secrets.md, /audit/03-agent-rules.md,
        /audit/templates/finding.md, /audit/templates/schema-conventions.md,
        /audit/modules/<Mxx>.md  y el extracto /audit/docs-extracts/<Mxx>.md,
        más los schemas listados en "Contexto" del módulo.

Tarea:
1. Inventario de archivos del módulo (rutas indicadas en <Mxx>.md): path + nº de líneas. Muéstralo y espera si falta algún archivo.
2. Revisa el código SOLO de ese módulo contra cada ítem del checklist. Contradice activamente la doc.
3. Escribe /audit/findings/<módulo>.md con: tabla de cobertura (ítem → estado) y hallazgos (templates/finding.md), estado "borrador".
4. Genera /audit/schemas/<módulo>.graphql siguiendo schema-conventions.md (borrador, sin @finding aún).
5. Cierra con: archivos NO revisados, hipótesis, y contratos que otros módulos deben cumplir.
No modifiques código del proyecto.
```
