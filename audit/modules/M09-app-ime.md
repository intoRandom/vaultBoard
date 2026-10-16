# M09 · app-ime (servicio de teclado)
**Prefijo:** IME · **Rutas:** `app/**/ime/**`
**Contexto:** schemas `app-session`, `app-ui`, `app-panel` · **Doc:** `docs-extracts/M09-app-ime.md`

## Checklist
- IME-01 `SecureInputMethodService`: estado sensible (`cryptoPassphraseState`, `cryptoMessageInputState`) como `String`; limpieza en `onFinishInput/onFinishInputView/onDestroy`.
- IME-02 Redirección de teclado: cuando `showCrypto=true`, ningún evento ni clipboard llega al host; caminos que se escapan (acciones del teclado, atajos, IME actions).
- IME-03 `InputConnection` a medida: filtrado de eventos; `commitText`, `deleteSurroundingText`, `performEditorAction`; fugas al host.
- IME-04 `EditorInfo.packageName`: origen (spoofable), uso en `registerHost`, null/vacío.
- IME-05 Respeto de `inputType` password/incognito (`IME_FLAG_NO_PERSONALIZED_LEARNING`) del host.
- IME-06 `ComposeIMEOwners`/`KeyboardView`: ciclo de vida del `ComposeView`; recreación durante prompt biométrico; estado que persiste.
- IME-07 `CryptoPanelHost`: apertura/cierre, invalidación de sesión con panel abierto, transición de estado.
- IME-08 Receivers registrados (`ACTION_SCREEN_OFF`): registro/desregistro, exportación.
- IME-09 Semantics de Compose del plaintext (lectura por `AccessibilityService`) — registrar como riesgo conocido y verificar si hay mitigación (`clearAndSetSemantics`, `importantForAccessibility`, `FLAG_SECURE`).
- IME-10 `FLAG_SECURE` sobre ventana del IME; overlays.
- IME-11 Manifest del servicio: `BIND_INPUT_METHOD`, `exported`, `meta-data`; settings activity.
- IME-12 Logs/`Toast`/excepciones con datos sensibles; `onEvaluateFullscreenMode`/extract UI.
- IME-13 Portapapeles propio e historial desde el teclado (coordinación con M08).

## Schema debe incluir
Service y composables de panel con estados sensibles (`@secret`), `@untrusted(source:"HOST_PACKAGE")`, `@sink`, `@exported`.
