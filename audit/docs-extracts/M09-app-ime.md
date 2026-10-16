# Extracto de documentación — M09 app-ime
Fuente: §1 (regla de diseño), §5.5 y filas de §10 (pantalla, accesibilidad). Tratar como hipótesis a verificar contra el código.

## §1 · Regla de diseño fundamental

Los dos frontends de la app — Main App (Activity) e IME (Service, teclado + panel cripto) — nunca conviven activos a la vez. Cada uno se registra como "host" ante `SessionVault`; cualquier cambio de host (incluyendo alternar entre Main App e IME) invalida la sesión activa del lado contrario.

## §5.5 · Redirección de teclado dentro del panel

Mientras el panel está abierto (`showCrypto = true`), toda pulsación física y toda acción de clipboard se redirige exclusivamente a uno de dos campos, nunca al input real del host: el campo de passphrase (`CryptoPanelUiState.Idle`) o el campo de mensaje (`CryptoPanelUiState.Unlocked` con `CryptoPanelState.Init`). El estado de ambos campos vive en `SecureInputMethodService` (`cryptoPassphraseState`, `cryptoMessageInputState`), no dentro de los composables — necesario porque el `ComposeView` puede recrearse mientras el prompt biométrico está en pantalla, y el Service es quien sobrevive a ese ciclo. Enter no actúa como submit en ningún campo (inserta salto de línea); el envío/confirmación siempre pasa por un botón dedicado.

## §10 · Filas de seguridad

| Área                         | Mecanismo                                        | Remediación / detalle                                                |
| ---------------------------- | ------------------------------------------------ | -------------------------------------------------------------------- |
| Pantalla                     | `FLAG_SECURE`                                    | Validado sobre el overlay del IME                                    |
| Accesibilidad (panel cripto) | Sin soporte a `AccessibilityService` de terceros | Pendiente, requisito duro antes de dar el panel por completo         |

## §4.5 · Nota relacionada (SecurityAuthBlock en el IME)
Dentro del panel cripto no se puede abrir otro teclado sobre el propio IME; toda pulsación física se redirige al campo activo del panel vía un `InputConnection` a medida en `KeyboardView`.

## §5.4 · Nota relacionada (inserción en host)
`onEncryptAndSend` inserta el resultado en el input activo del host vía `TextInserter`. Al insertar: `commitText(mensaje)` + `commitText("\n")`.

## §11 · Pendientes relacionados
- 4. **Accesibilidad del panel cripto**: restricción de `AccessibilityService` de terceros — requisito duro antes de dar el panel por completo.
- 6. **Revisión de edge cases de invalidación de sesión**: ventana flotante, comportamiento exacto al cambiar entre dos apps de mensajería con el teclado abierto en ambas.

## §9 · Módulos relacionados (referencia)
- `app/ime/`: SecureInputMethodService, KeyboardView, CryptoPanelHost, ComposeIMEOwners