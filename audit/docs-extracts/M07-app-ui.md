# Extracto de documentación — M07 app-ui
Fuente: §4.5 y §8. Tratar como hipótesis a verificar contra el código.

## §4.5 · `SecurityAuthBlock` — bloque de autenticación unificado

Componente compartido entre Main App e IME, cuatro modos (`SETUP_NEW`, `LOGIN`, `CHANGE_SECURITY`, `CRITICAL_ACTION`), reemplaza toda lógica de passphrase/biometría duplicada.

- El campo de passphrase actual admite un puente opcional de estado externo (`externalCurrentPassphrase` / `onExternalCurrentPassphraseChange`): si son `null` (uso normal en Main App), el componente maneja su propio estado interno y el usuario escribe con el teclado del sistema. Si vienen provistos (uso del IME), el valor y los cambios se delegan al caller — necesario porque **dentro del panel cripto no se puede abrir otro teclado sobre el propio IME**; toda pulsación física se redirige al campo activo del panel vía un `InputConnection` a medida en `KeyboardView`.
- Devuelve `AuthBlockResult.Ready(currentPassphrase, newPassphrase, authenticatedCipher, currentInnerWrapped, freshDbKey)` — el caller decide qué hacer con cada campo según su propio flujo.

## §8 · Sistema de UI compartido

- **`MenuScreen`**: shell único para pantallas y subpantallas — título grande centrado (raíz) o pequeño con flecha atrás (subpantalla), lista de `blocks` con espaciado fijo, scrollable, limpieza garantizada vía `onDispose`.
- **`SecurityAuthBlock`**: ver sección 4.5.
- **`PassphraseField`**: input reusable con máscara y toggle de visibilidad.
- **`BottomNavBar`**: navegación inferior de Main App (Contacts / Settings / About).
- **`SecureKeyboardTheme`**: fix de contraste en modo oscuro vía `Surface`, sin `fillMaxSize()` para no reclamar toda la altura disponible dentro del IME.

## §2 · Features relacionadas
- Borrado de contacto implementado: `DeleteContactScreen`, gateada con `SecurityAuthBlock(CRITICAL_ACTION)`.
- Barra de navegación inferior en Main App (Contacts / Settings / About).
- Modo pánico: placeholder de UI en Settings (botón deshabilitado), sin lógica implementada.