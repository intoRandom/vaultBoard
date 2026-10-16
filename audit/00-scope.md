# Alcance, amenazas y severidad

## Alcance
- Análisis estático de código Kotlin/Gradle/Manifest. Sin ejecución, sin dispositivo, sin Frida.
- Se verifica que las protecciones se *soliciten* correctamente (flags, parámetros), no su efecto en runtime.

## Amenazas consideradas (a nivel código)
- **T1** Atacante con acceso al almacenamiento de la app (filesystem, backup).
- **T2** Atacante que controla ciphertext (clipboard/mensajería) o el QR escaneado: input no confiable.
- **T3** App maliciosa en el mismo dispositivo (IPC, componentes exportados, clipboard, accesibilidad).
- **T4** Compromiso futuro de la identity key (forward secrecy).
- **T5** Error de implementación: crypto mal usada, races, fugas de secretos en memoria/logs/estado UI.

## Severidad
| Nivel | Criterio |
|---|---|
| Crítica | Rompe confidencialidad/autenticidad sin precondiciones fuertes; exposición directa de DB_KEY/identity/plaintext |
| Alta | Exige una precondición realista (T2/T3) o debilita una garantía documentada |
| Media | Defensa en profundidad ausente o explotable solo combinada con otro fallo |
| Baja | Mala práctica con impacto limitado |
| Info | Observación, deuda técnica, desviación documental sin impacto de seguridad |

## Estados de verificación (obligatorio por ítem de checklist)
`VERIFICADO` (confirmado en código, cita archivo:línea) · `HALLAZGO` (con ID) · `NO_DETECTADO` (se buscó y no apareció; no es prueba de ausencia) · `NO_VERIFICABLE` (requiere runtime/otro módulo) · `NO_REVISADO`.
