<p align="center"><img src="logo.png" width="128" alt="vaultBoard logo"></p>

# vaultBoard

An Android keyboard that encrypts your messages and files before they reach any messaging app.

You write in vaultBoard, and the app you are using (WhatsApp, Telegram, SMS, email...) only receives encrypted text. The other person opens it with vaultBoard on their phone. There are no accounts and no servers, and the app has no internet permission.

> [!WARNING]
> **Beta, without an external security audit.** Do not rely on vaultBoard where a mistake could put someone in danger. There is no backup: uninstalling the app deletes your identity, your contacts and your saved items.

## What it does

- **Everyday keyboard**, based on LatinIME (AOSP / LineageOS), with a button that opens the crypto panel.
- **Encrypted messages** through any app that can carry text.
- **Encrypted files** of any type, up to 100 MB, sent as a `.vltb` attachment.
- **Vault**: keeps received texts and files encrypted. It shows images (JPEG, PNG, GIF, WebP, HEIC, AVIF), PDF and text; other files can be exported.
- **Contacts by QR code**, in person or remotely, with a 60-digit security code to check that nobody replaced the codes on the way.
- **Two encryption types per contact**: Standard, and Post-quantum, which adds ML-KEM-768.
- **Three security levels**, from fingerprint or phone PIN only, to also asking for a passphrase in every critical action.
- **Local alerts** for signs of root, tampering, debuggers, emulators and third-party accessibility services.

## Install

You need Android 12 or later on a 64-bit ARM phone (`arm64-v8a`), like almost every recent one, with a fingerprint or a screen lock (PIN, pattern or password) set up. It has been tested on Android 12 and 13; Android 14 and later still need testing.

1. On your phone, download the `.apk` file from [Releases](https://github.com/intoRandom/vaultBoard/releases). Do not install copies from other sites or chats.
2. Open it. Android asks for permission to install apps from your browser or file manager. You can remove that permission afterwards.
3. Open vaultBoard and follow the guide below.

Play Protect may warn that it does not know the app, and some countries limit the installation of apps from developers that Google has not verified.

To update, install the new version over the previous one. **Do not uninstall the app, or you will lose your data.** Android only accepts an update signed with the same key.

<details>
<summary>Check that the APK is authentic (optional)</summary>

Every release includes the SHA-256 of its APK. Compare it with your file:

```bash
sha256sum vaultBoard-*.apk
```

You can also check who signed it, with `apksigner` from the Android SDK:

```bash
apksigner verify --print-certs vaultBoard-*.apk
```

The certificate's SHA-256 must be:

```
1a46e6bd9d96a7d3181dcbca5997fb7154949cdecdf9be0cf174830f70926ca3
```

</details>

## Quick guide

### 1. Set up the keyboard

Open vaultBoard and follow the two steps on the first screen:

1. **Open keyboard settings** and turn on vaultBoard. Android shows a standard warning for every keyboard: that it could collect what you type. vaultBoard has no internet permission, so it cannot send anything.
2. **Choose keyboard** and select vaultBoard.

Then choose a security level. You can change it later in Settings.

| Level | What it asks for |
| --- | --- |
| Low | Fingerprint or phone PIN |
| Medium | Also a passphrase when you unlock and when you scan a contact's code |
| High | Also a passphrase for every critical action |

The passphrase cannot be recovered if you forget it.

vaultBoard only works while its own keyboard is selected, so that no other keyboard sees your passphrase or messages.

### 2. Add a contact

Both people need vaultBoard. One invites and the other answers:

1. **Ana** opens Contacts → **New contact**, chooses the encryption type and shows or shares the QR code.
2. **Luis** opens Contacts → **Scan QR**, scans it with the camera or from a picture, saves the contact and gets a reply code.
3. **Ana** scans that reply, also with **Scan QR**.
4. Both open the contact, choose **Verify contact** and compare the security code in person or on a call, never in the chat where they shared the QR codes.

With Post-quantum, the person who invited has to send the first message.

### 3. The crypto panel

The crypto panel is the screen where you write and read encrypted messages. To open it, tap any text field in your chat app and press the **padlock** at the end of the keyboard's suggestion strip. The padlock does not appear inside vaultBoard itself.

**To send a message:** open the panel, choose the contact, write the message and press **Encrypt and insert**. The encrypted text appears in the chat, and you send it as usual. If it is not inserted, press **Paste encrypted message**, next to the padlock.

**To read a message:** copy the encrypted text in the chat, tap the text field and press the padlock. The panel opens the copied message.

> [!IMPORTANT]
> Each message can only be opened once. To keep it, press **Save to vault** before closing it.

### 4. Send and receive files

**To send:** in the crypto panel, press **Attach file** and then **Encrypt and share**. You may need to choose the chat again.

**To receive:** open or share the `.vltb` file from the chat with vaultBoard, or save it and use **Open file** in Vault. It stays in Vault, encrypted.

## How it protects your messages

| Purpose | Mechanism |
| --- | --- |
| Key agreement | X25519 with long-term and ephemeral keys, plus ML-KEM-768 in Post-quantum contacts |
| Messages | Symmetric ratchet (one key per message) and AES-256-GCM |
| Files | A random AES-256-GCM key per file, authenticated in 64 KiB blocks |
| Local database | SQLCipher, with a random key protected by the Android Keystore, which requires your fingerprint or phone PIN |
| Passphrase (Medium and High) | Argon2id combined with a Keystore key that cannot leave the phone |

## What it does not protect

- **Who you talk to and when.** The messaging app still sees that; vaultBoard only hides the content.
- **A compromised phone.** Someone in full control of the phone can read what you read. The alerts can be evaded.
- **Contacts you have not verified.** If somebody replaced both QR codes, only comparing the security code reveals it.
- **Future messages after a session key is stolen.** Old messages stay protected, but there is no automatic recovery: renew the contact.
- **What leaves the app.** Exported files are stored unencrypted, and the other person can always share what they receive.

## Build

To build it yourself, you need:

- JDK 17
- Android SDK Platform 37.2
- Android NDK 28.2.13676358, for the keyboard's native library

```bash
export ANDROID_HOME=/path/to/Android/Sdk
./gradlew :app:assembleDebug
```

The APK is created in `app/build/outputs/apk/debug/`. Debug builds are for testing, not for daily use, and cannot be updated to an official release: the signature is different.

To run the unit tests:

```bash
./gradlew testDebugUnitTest :core-domain:test :core-crypto:test :core-format:test :core-messaging:test
```

## Project layout

| Modules | Content |
| --- | --- |
| `app` | Main app, which connects everything |
| `core-*` | Cryptography, formats, storage, session and shared UI |
| `feature-*` | Screens: setup, login, contacts, crypto panel, vault, settings and keyboard wiring |
| `keyboard-latin` | LatinIME with [few changes](keyboard-latin/UPSTREAM.md) |

The [design document](docs/design.md) explains how it works and why.

## Contributing

Reviews, bug reports and suggestions are welcome: see [CONTRIBUTING.md](CONTRIBUTING.md). Report security problems **privately**, as explained in [SECURITY.md](SECURITY.md).

If you find vaultBoard useful, you can [support its development](https://buymeacoffee.com/intorandom).

## License

[Apache License 2.0](LICENSE). You can use, modify and distribute the code, also commercially, as long as you keep the license and the credits in [NOTICE](NOTICE) and state your changes. The license does not grant the right to use the vaultBoard name or logo as your own: please give forks a different name.
