# Contributing

Thank you for helping. Code reviews, bug reports and suggestions are as valuable as code.

- **Security problems**: report them privately, as explained in [SECURITY.md](SECURITY.md). Never in a public issue.
- **Bugs and ideas**: open an [issue](https://github.com/intoRandom/vaultBoard/issues). Never include passphrases, QR codes, security codes or messages.
- **Code**: for anything bigger than a small fix, open an issue first, so that we agree on the approach before you spend time on it.

The [design document](docs/design.md) explains how the app works and why. To add a feature, see its section 16.1.

## Principles

- **No Internet**, telemetry, closed libraries or Google services.
- **Simplicity**: the smallest change that solves the problem.
- **A single implementation per action.** Look for an existing one and extend it before writing another.
- **Compatible licenses**: Apache-2.0 or similar, without copyleft. Add the notice to `NOTICE`.
- Code comments and visible texts are in English. Visible texts go in `core-i18n`.

## Build and check

You need JDK 17, Android SDK Platform 37.2 and NDK 28.2.13676358, with `ANDROID_HOME` pointing to the SDK.

```bash
./gradlew :app:assembleDebug
./gradlew testDebugUnitTest :core-domain:test :core-crypto:test :core-format:test :core-messaging:test
./gradlew lintDebug
```

With little memory, run them one at a time and add `--no-parallel --max-workers=2`.

The tests for migrations and SQLCipher need a phone or an emulator. They are installed as a separate app and do not touch vaultBoard's data:

```bash
./gradlew :core-storage:connectedDebugAndroidTest
```

Please test your change on a real phone. Messaging changes need two, with the same version.

## Take special care with

- **`Sk1Header`, `QrPayload`, `QrKeyExchange`, `RatchetInit` and `VltbFile`**: a change breaks compatibility between phones and requires raising the format's version.
- **`SafetyNumber`**: a change makes two versions show different codes for the same contact, as if there were an attack.
- **BouncyCastle updates**: if the result of Argon2id changed, nobody could unlock the app. `PassphraseKdfTest` checks it.
- **Database tables**: they always need a migration (section 5.9). There is no backup to recover from a mistake.
- **`SecureInputMethodService`**: do not rename it, or users lose the enabled keyboard.
- **Leaving for another app**: it must never keep the session open, except through `LockException` (section 5.8).
- **`keyboard-latin`**: mark every change to the original code with a `vaultBoard` comment and record it in its `UPSTREAM.md`.

## Pull requests

Explain what changes and why, and which phones and Android versions you tested. Contributions are accepted under the project's [Apache License 2.0](LICENSE).
