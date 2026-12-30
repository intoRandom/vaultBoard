# Origen de keyboard-latin

LatinIME, el teclado de Android (AOSP), en la versión que mantiene LineageOS. Licencia Apache-2.0 (`java/NOTICE`).

- Repositorio: https://github.com/LineageOS/android_packages_inputmethods_LatinIME
- Rama: `lineage-24.0`
- Commit: `a765bfeddb42edd7ded7240e79aa2939f1aef240` (2026-12-15)
- Copiado: `java/` (sin `shared.keystore`, `Android.bp` ni `lint-baseline.xml`), `common/src` y `native/jni` (sin tests)

## Cambios sobre el original

Los cambios de código llevan un comentario `vaultBoard`.

- `native/jni/AndroidNdk.mk`: desactivado el aviso `vla-cxx-extension`, que NDK 28 trata como error.
- `java/res`: espacio de nombres `apk/res/com.android.inputmethod.latin` cambiado por `apk/res-auto` (456 archivos), obligatorio en una biblioteca.
- `DictionaryInfoUtils`, `SubtypeLocaleUtils`: el paquete de los recursos se obtiene en ejecución. El original lo deduce de `R.class`; en una biblioteca eso no encuentra los diccionarios ni los nombres de idioma, y no da ningún error.
- `KeyboardTextsSet`, `SubScreenFragment`: ya no exigen que el título de la app sea un recurso. En vaultBoard es texto fijo y el teclado se cerraba al abrirse.
- `values-night/themes-you-colors.xml`: colores equivalentes para Android 12L y 13. Los originales (`system_*_dark`) solo existen desde Android 14 y dejaban las sugerencias transparentes; están en `values-night-v34`.
- `InputAttributes`, `SettingsValues`: en las pantallas de la propia app no hay sugerencias, corrección, aprendizaje ni sugerencia del clipboard. El aprendizaje viene apagado en las demás.
- `EmojiPalettesView`: los emojis escritos en la propia app, o en campos que piden no aprender, no pasan a Recientes.
- `SystemBroadcastReceiver`: ya no gestiona icono ni descargas, ni mata el proceso cuando el teclado no es el activo (cerraría toda la app).
- `SuggestionStripView`, `LatinIME`, `suggestions_strip.xml`: botones de la app anfitriona en la franja, en el lugar del micrófono (`addHostKey`).
- `key_styles_common.xml`, `key_space_5kw.xml`, `row_pcqwerty5.xml`, `LatinIME`: la tecla del globo (`languageSwitchKeyStyle`) abre los ajustes del teclado y convive con la de emojis. No aparece en las pantallas de la app. Los ajustes ya no salen al mantener pulsada la coma.
- `LatinIME`, `RichInputMethodManager`, `FloatingKeyboardController`: mantener pulsado el espacio cambia de idioma; ninguna acción del teclado abre el selector de Android ni pasa a otro teclado.
- `RichInputConnection`, `InputLogic`, `LatinIME`: al dejar un campo se sobrescribe el texto que el teclado recordaba de él (`forgetTypedText`).
- `SettingsActivity`: `FLAG_SECURE`, tarea propia y fuera de Recientes.
- Diccionario personal: aviso de que otros teclados pueden leerlo.

## Eliminado

- Descarga de diccionarios (`dictionarypack`, `BinaryDictionaryFileDumper`), cuentas, contactos, asistente inicial, corrector para otras apps (`spellcheck`), petición de permisos, copia de seguridad, ajustes de depuración, volcado de diccionarios e icono.
- Sugerencias de autocompletado en la franja (`InlineSuggestionsStrip`, `androidx.autofill`): mostraban el gestor de contraseñas de Google.
- Dictado por voz: icono, ajuste y paso al servicio de voz de otra app.
- Todos los permisos salvo `VIBRATE`, y el permiso y receptor `HIDE_SOFT_INPUT`.

La app que use este módulo debe declarar `androidResources.noCompress += "dict"`: no se hereda de la biblioteca, y los diccionarios se leen directamente del APK.
