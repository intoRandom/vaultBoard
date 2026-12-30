# Origin of keyboard-latin

LatinIME, the Android (AOSP) keyboard, in the version maintained by LineageOS. Apache-2.0 license (`java/NOTICE`).

- Repository: https://github.com/LineageOS/android_packages_inputmethods_LatinIME
- Branch: `lineage-24.0`
- Commit: `a765bfeddb42edd7ded7240e79aa2939f1aef240` (2026-12-15)
- Copied: `java/` (without `shared.keystore`, `Android.bp` or `lint-baseline.xml`), `common/src` and `native/jni` (without tests)

## Changes to the original

Code changes carry a `vaultBoard` comment.

- `native/jni/AndroidNdk.mk`: disabled the `vla-cxx-extension` warning, which NDK 28 treats as an error.
- `java/res`: namespace `apk/res/com.android.inputmethod.latin` changed to `apk/res-auto` (456 files), required in a library.
- `DictionaryInfoUtils`, `SubtypeLocaleUtils`: the resources' package is obtained at runtime. The original deduces it from `R.class`; in a library that finds neither the dictionaries nor the language names, and gives no error.
- `KeyboardTextsSet`, `SubScreenFragment`: they no longer require the app's title to be a resource. In vaultBoard it is a literal, and the keyboard crashed when opening.
- `values-night/themes-you-colors.xml`: equivalent colors for Android 12L and 13. The original ones (`system_*_dark`) only exist since Android 14 and left the suggestions transparent; they are in `values-night-v34`.
- `InputAttributes`, `SettingsValues`: on the app's own screens there are no suggestions, correction, learning or clipboard suggestion. Learning is off by default in the others.
- `EmojiPalettesView`: emojis typed in the app itself, or in fields that ask not to learn, are not added to Recents.
- `SystemBroadcastReceiver`: it no longer manages an icon or downloads, nor kills the process when the keyboard is not the active one (it would close the whole app).
- `SuggestionStripView`, `LatinIME`, `suggestions_strip.xml`: buttons of the host app in the strip, in the place of the microphone (`addHostKey`).
- `key_styles_common.xml`, `key_space_5kw.xml`, `row_pcqwerty5.xml`, `LatinIME`: the globe key (`languageSwitchKeyStyle`) opens the keyboard settings and coexists with the emoji key. It does not appear on the app's screens. The settings no longer open with a long press on the comma.
- `LatinIME`, `RichInputMethodManager`, `FloatingKeyboardController`: a long press on the space bar changes the language; no keyboard action opens Android's selector or switches to another keyboard.
- `RichInputConnection`, `InputLogic`, `LatinIME`: when leaving a field, the text the keyboard remembered from it is overwritten (`forgetTypedText`).
- `SettingsActivity`: `FLAG_SECURE`, its own task and outside Recents.
- Personal dictionary: a notice that other keyboards can read it.

## Removed

- Dictionary downloads (`dictionarypack`, `BinaryDictionaryFileDumper`), accounts, contacts, setup wizard, spell checker for other apps (`spellcheck`), permission requests, backup, debug settings, dictionary dump and icon.
- Autofill suggestions in the strip (`InlineSuggestionsStrip`, `androidx.autofill`): they showed Google's password manager.
- Voice typing: icon, setting and switch to another app's voice service.
- Every permission except `VIBRATE`, and the `HIDE_SOFT_INPUT` permission and receiver.

The app that uses this module must declare `androidResources.noCompress += "dict"`: it is not inherited from the library, and the dictionaries are read directly from the APK.
