# M05 · core-panic
**Prefijo:** PN · **Rutas:** `core-panic/**` · **Contexto:** ninguno · **Doc:** `docs-extracts/M05-core-panic.md`

## Checklist
- PN-01 Confirmar placeholder inerte: sin lógica, sin efectos al cargar la clase.
- PN-02 Sin código muerto con efectos laterales (borrado parcial, etc.).
- PN-03 Dependencias innecesarias en gradle; permisos solicitados sin uso.
- PN-04 Referencias desde otros módulos (grep inverso) que asuman comportamiento inexistente (falsa sensación de seguridad en UI/doc).

## Schema debe incluir
Tipos públicos existentes (puede quedar casi vacío) con `@unverified` si algo no es concluyente.
