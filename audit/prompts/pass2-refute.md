# Pasada 2 — Refutar (sesión nueva, sin el historial de p1)

```
Cargar: /audit/00-scope.md, /audit/03-agent-rules.md, /audit/modules/<Mxx>.md,
        /audit/findings/<módulo>.md, /audit/schemas/<módulo>.graphql.

Tarea:
1. Para CADA hallazgo: abre el archivo y la línea citados; confirma que el fragmento existe literalmente y que el impacto es alcanzable (camino de llamada, precondiciones, amenaza T#).
2. Marca: validado | descartado (motivo) | severidad ajustada (motivo). Rellena "Validación p2".
3. Busca lo que p1 omitió: re-ejecuta el checklist con foco en ítems NO_DETECTADO y NO_REVISADO usando búsquedas dirigidas (grep de patrones: Random, ==, contentEquals, Log., println, printStackTrace, String para secretos, fallback, catch vacío).
4. Verifica que el schema coincide con el código (firmas, @secret, @zeroizes, @throws). Lista discrepancias.
5. Actualiza /audit/findings/<módulo>.md.
No modifiques código del proyecto.
```
