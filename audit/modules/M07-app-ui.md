# M07 · app-ui (componentes compartidos y pantallas)
**Prefijo:** UI · **Rutas:** `app/**/ui/components/**`, `ui/theme/**`, pantallas (`LoginScreen`, `SettingsScreen`, `ContactsScreen`, `ChangeSecurityScreen`, `DeleteContactScreen`, `AboutScreen`), `MainActivity`
**Contexto:** `schemas/app-session.graphql` · **Doc:** `docs-extracts/M07-app-ui.md`
(QR se audita en M10; panel en M08/M09.)

## Checklist
- UI-01 `SecurityAuthBlock`: 4 modos; `CRITICAL_ACTION` no saltable por navegación/estado; validación de passphrase.
- UI-02 Puente `externalCurrentPassphrase`: dónde vive el estado; quién lo zeroiza.
- UI-03 Passphrase en `String`/`mutableStateOf`/`remember`; `rememberSaveable` o `Bundle` con secretos (persisten en el proceso/restauración).
- UI-04 `PassphraseField`: tipo de teclado password, autofill desactivado, `NoPersonalizedLearning`, máscara, `semantics` que expongan texto.
- UI-05 `AuthBlockResult.Ready`: contiene passphrases/keys; `toString`/`copy`/`equals`; ciclo de vida del objeto.
- UI-06 `FLAG_SECURE` en `MainActivity`; pantallas que muestran datos sensibles (fingerprint, mensajes).
- UI-07 `DeleteContactScreen`: gate correcto; operación realmente atada a `CRITICAL_ACTION`; borrado completo (ratchet incluido).
- UI-08 `ChangeSecurityScreen`: validación, downgrade permitido sin re-auth fuerte.
- UI-09 `MenuScreen`/`BottomNavBar`: estado entre rutas tras invalidación de sesión (¿se reinicia el flujo?).
- UI-10 `MainActivity`: intents entrantes, deep links, exportación, `onNewIntent`.
- UI-11 Logs/Toast con datos sensibles.
- UI-12 Limpieza `onDispose`/`DisposableEffect` efectiva sobre secretos.

## Schema debe incluir
Composables públicos con parámetros sensibles (`@secret`), `AuthBlockResult`, rutas/pantallas con `@requires`, componentes Android.
