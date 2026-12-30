# vaultBoard — Design

How vaultBoard works and why it was built this way. It describes the current code; changes between versions are in the [changelog](../CHANGELOG.md).

Code comments cite the section numbers, so keep them stable.

1. [Overview](#1-overview)
2. [License and dependencies](#2-license-and-dependencies)
3. [Platform](#3-platform)
4. [Cryptographic architecture](#4-cryptographic-architecture)
5. [Security model: identity, DB_KEY and levels](#5-security-model-identity-db_key-and-levels)
6. [Keyboard](#6-keyboard)
7. [Crypto panel](#7-crypto-panel)
8. [QR exchange](#8-qr-exchange)
9. [Post-quantum protection](#9-post-quantum-protection)
10. [Privacy](#10-privacy)
11. [Local risk detection](#11-local-risk-detection)
12. [Why there is no panic button](#12-why-there-is-no-panic-button)
13. [Shared UI](#13-shared-ui)
14. [Encrypted files](#14-encrypted-files)
15. [Vault](#15-vault)
16. [Project structure](#16-project-structure)
17. [Threats and protections](#17-threats-and-protections)

## 1. Overview

A native Android keyboard that works as an encryption layer over any messaging app (WhatsApp, Telegram, SMS...) and also as an everyday keyboard. It inserts text directly into the active app, without depending on its APIs. The messaging app only carries the ciphertext, or the encrypted file (`.vltb`).

**Goal**: privacy of the content, not anonymity of the transport. The messaging app is assumed to reveal who talks to whom; the content must be unreadable for everyone but the recipient.

**Basic rules**:

- **Separate frontends**: the Main App (activity) and the keyboard with its crypto panel never share an open session. Each one registers as a "host" in `SessionVault`, and changing host invalidates the other's session (5.8).
- **No Internet**: no network permission, telemetry or remote crash reports. Every check is local.
- **Few permissions**: only those with a clear use, and never `QUERY_ALL_PACKAGES`.

## 2. License and dependencies

- **License**: Apache-2.0 (`LICENSE` and `NOTICE`).
- **Third-party code**: only licenses compatible with Apache-2.0 and without copyleft. The notices are in `NOTICE` and can be read in the app (About → Licenses). Development and test tools that are not in the APK may use another free license.
- **No closed libraries or Google services**: ZXing generates and reads the QR codes, instead of ML Kit, which is closed and includes telemetry.

## 3. Platform

`minSdk 31` (Android 12); `targetSdk` and `compileSdk` follow the latest stable version. The layout is edge-to-edge in the Main App and the keyboard.

Tested on Android 12 and 13 (Xiaomi/MIUI). Not yet tested on Android 14 or later, nor on other manufacturers.

## 4. Cryptographic architecture

```
X25519 (key agreement per contact)   [+ ML-KEM-768 in Post-quantum contacts, section 9]
↓
HKDF with a random salt per exchange (per direction: chain_key_0 and tag_key)
↓
Symmetric ratchet (chain key → message key, per message)
↓
AEAD (AES-256-GCM)
```

- Private keys are never shared or exported.
- The ratchet gives forward secrecy for past messages. It does not protect future ones if the session keys are stolen, because it is not a double ratchet: the contact has to be renewed.
- **Encryption type** (`RatchetMode`): chosen when creating the invitation, and it **cannot be changed**. To use another type with the same person, an additional contact is created; the previous one keeps working.

| Type | Code | What it does |
| --- | --- | --- |
| Standard (default) | 0 | X25519 and a symmetric ratchet |
| Post-quantum | 3 | The same ratchet, with initial keys from X25519 + ML-KEM-768 (section 9) |

Codes 1 (no ratchet, discarded for being weaker) and 2 (double ratchet) are reserved and must not be reused.

### Primitives (`core-crypto`)

- **`SymmetricRatchet`**: advances the chain key one step per message with HMAC-SHA256 and derives a different message key each time. It cannot go back.
- **`MessageLocator`**: identifies messages (see "Routing tag").
- **`AeadCipher`**: the only AES-256-GCM with keys in memory: messages, files (`FileCipher`) and keys protected with the passphrase. What the Android Keystore encrypts is separate, because its key never leaves the system. Random 96-bit nonce per message. It also authenticates the tag and the header. With invalid authentication it throws `AEADBadTagException`, without a partial result.
- **`Hashes`** and **`secureRandomBytes`**: the only place for hashes and random bytes of the protocol.
- **`Fingerprint`**: SHA-256 of a contact's public key, truncated to 16 bytes. A fixed identifier for lookups; it is not the message tag or the security code.

### Messaging engine (`core-messaging`)

`MessageEngine` identifies the sender, encrypts and decrypts. It is pure Kotlin, without DB or UI: it receives the contact and its state already loaded, and returns the result with the **next state**, which the caller stores in the same DB transaction.

- `identify` searches for messages anywhere in the text and, if there are several, prefers the first readable one. It distinguishes no message, another version, unknown sender, own, already read, out of sync and readable.
- `canSend` is false when a Post-quantum invitation was answered and nothing has arrived yet (section 8). `encrypt` requires it, for texts and files.
- Each `RatchetMode` has a registered `RatchetStrategy`. Both types use `SymmetricRatchetStrategy`.
- `MessageContent` is a text or a file's envelope (section 14). Each type has its own `Sk1Header.version`, which is authenticated, so one cannot pass for another.

### 4.1 Ratchet synchronization

Identifying a message does not depend on the chain; only decrypting it advances the chain.

- **Skips of up to 1,000 messages**, lost or encrypted and never sent. Beyond that, the message is shown as out of sync, and repeating the QR exchange fixes it.
- **Skipped keys**: up to 100 per contact, for messages that arrive late. They are deleted when used; past the limit, the oldest are discarded.
- **Message already read**: an earlier position without a stored key. The decrypted text is not kept.
- **Own message**: recognized by the sending tag. The app shows who it was written to, but it cannot be read again, because that would require keeping its keys.
- The state is only stored if decryption authenticates, in a real DB transaction: all or nothing.

#### Renewing without cutting the conversation (`ContactSessions`)

When the exchange is repeated with a contact, the previous session is kept until a message arrives with the new one. Meanwhile both can read. This way, a forged invitation, or a response nobody scanned, changes nothing.

- **It writes with the newest confirmed session**: the inviter uses the new one, already proven by the seal; the responder uses the previous one until the first message arrives.
- **At most two**: renewing again keeps the confirmed one and discards the one never used.
- **Limits**: the previous keys live a little longer. If the contact is renewed because it was out of sync, the inviter must write first, as the screens explain. Before a new contact's first message there is nothing confirmed to keep.

### Routing tag

- `tag = HMAC(tag_key, 0x01 || position)[:8]`, with one `tag_key` per contact and direction, fixed during the session. It changes in every message and recognizes any position, in any order.
- **Hidden position**: `counter = position XOR HMAC(tag_key, 0x02 || nonce)[:8]`. An observer sees neither the order nor the number of messages.
- **Accepted limit**: whoever extracts the decrypted DB gets the `tag_key` and can tell which old messages belonged to each contact, but not read them.

### Contact verification

Detects that someone **replaced the QR codes** during a remote exchange. Reading a QR code is useless, since it only carries public keys. But whoever controls the chat can replace both codes with their own, and then read and forward every message without being noticed.

- **Code** (`SafetyNumber`): 60 digits in 12 groups of 5, derived with SHA-512 from a version label and the two sorted public keys. Both phones show the same one; after a replacement, each shows a different one. It is not secret. The length matters: finding two fake keys with the same code costs about 2^99 operations with 60 digits, and only 2^66 with 40.
- **How to compare it**: in person, or on a call recognizing the other person. **Never in the same chat**: whoever replaced the QR code can replace the number too. The channel does not need to be secret, only hard to impersonate.
- **What it covers**: the X25519 identities, in both types. The seal of the response protects everything else in the codes, including the ML-KEM part (section 8).
- **Always explicit**: scanning with the camera does not verify, because the app cannot tell the person's phone from any other screen. Each person confirms on their own phone, and the mark can be removed.
- **Once per contact**: renewing the session keeps the public key and therefore the verification. If the person reinstalls, they have another key and appear as a new, unverified contact.
- **Warnings**: in the contact list, the crypto panel and the vault. They never prevent sending or opening.
- **Limits**: it does not protect if the voice is convincingly imitated, if the phone is compromised, or if the user confirms without comparing.

### SK1 message format (`core-format`)

```
SK1:<routing-tag-b64>:<header-b64>:<payload-b64>
```

- **`Sk1Header`**: 10 bytes: version (1), `ratchetMode` (1) and the masked counter (8, big-endian). Version 2 is a message and 3 is a file's envelope. Any other is reported as an unsupported version, not as an unknown message.
- **Payload**: 12-byte nonce and AEAD ciphertext. Segments use URL-safe Base64 without padding.
- `Sk1Message.parse` returns `null` for text that is not SK1 and never throws. `findAll` finds the messages even if the chat copies the date, the name or other text around them.

## 5. Security model: identity, DB_KEY and levels

### 5.1 Two secrets, two layers

| Secret | Layer 1 (Keystore) | Layer 2 (passphrase) |
| --- | --- | --- |
| **DB_KEY**, opens the database | Key that requires user authentication | `PassphraseEnvelopeCipher`, with Argon2id(passphrase) and the phone's key |
| **Identity private key** (X25519) | Key **without** required authentication, since it lives inside the unlocked DB | The same |

**Biometrics only protect DB_KEY.** In this document, "biometrics" and "fingerprint" also include the phone's PIN, pattern or password.

The DB only holds the identity key inside its passphrase envelope, never with the Keystore layer alone. That is why changing the level or the passphrase needs the current passphrase.

**Ephemeral keys of the invitations**: stored in the encrypted DB without a passphrase layer. They last as long as the invitation and are not enough without one of the two identity private keys (section 8).

**The passphrase can only be tried on the phone** (`DeviceSecret`): in Medium and High, the key of both envelopes is `HMAC_Keystore(Argon2id(passphrase, salt))`. The HMAC key cannot be extracted, so copying the app's data does not allow trying passphrases on another machine. It is created the first time something is protected with a passphrase, and never replaced. It does not ask for a fingerprint, because it is used before that step. With root, passphrases can still be tried, but only on the phone and at the pace of Argon2id.

**Low**: the passphrase is `""`, a public value, so the result of Argon2id is computed once and stored next to the DB_KEY envelope. Unlocking does not need to run it again. It is discarded when moving to Medium or High.

**Argon2id**: 64 MB, 3 iterations, parallelism 4, always off the main thread.

**Interrupted changes** (`SecurityUpdate`): the DB_KEY envelope is in DataStore and the identity envelope in the DB, so they cannot be written at the same time. A single DataStore write decides the change: level, DB_KEY envelope and a copy of the new identity envelope. If it is interrupted before, nothing changes; if it is interrupted after, the next unlock completes the DB and deletes the copy. That copy has the same two layers as in the DB.

### 5.2 Security levels

One level for the whole app, shared by the Main App and the keyboard.

| Level | Passphrase | When it asks |
| --- | --- | --- |
| **Low** | No | Fingerprint, once per session |
| **Medium** | Yes | Passphrase and fingerprint to enter; fingerprint for critical actions, plus the passphrase if they use the private key |
| **High** | Yes | Passphrase and fingerprint for every critical action. DB_KEY is never kept between operations, except while the crypto panel or Vault is open (5.4) |

There is a single flow, always in this order: passphrase if needed, fingerprint, action.

| Action | Low | Medium | High |
| --- | --- | --- | --- |
| Enter the Main App or the panel | Fingerprint | Passphrase + fingerprint | Passphrase + fingerprint |
| Return to the panel from the same app, within its time (5.7) | Nothing | Nothing | Passphrase + fingerprint |
| Read, encrypt, attach or save inside the panel | Nothing | Nothing | Nothing |
| Enter Vault | Nothing | Nothing | Passphrase + fingerprint |
| Create a QR code; rename, verify or delete a contact; export or delete in Vault; change times; view or cancel an invitation | Fingerprint | Fingerprint | Passphrase + fingerprint |
| Scan a QR code (uses the private key) | Fingerprint | Passphrase + fingerprint | Passphrase + fingerprint |
| Change the level or the passphrase | Fingerprint | Passphrase + fingerprint | Passphrase + fingerprint |

### 5.3 `level_app` and `level_db`

`level_app` (DataStore) decides which screen to show before unlocking. `level_db` (table `app_settings`) is the source of truth. They are synchronized after every successful unlock.

### 5.4 `SessionVault`

The only place that keeps or discards DB_KEY. There is one per process, shared by the Main App and the keyboard.

- **Low and Medium**: `withDbKey(null)` reuses the key of the open session.
- **High**: `SessionVault` keeps nothing and `isSessionActive` is never `true`. The key is derived once per complete flow, and screens hold it only in `HighKey`, which erases it when leaving and when the session is invalidated.
- **High in the crypto panel**: while open, the panel counts as a single flow and keeps the key from its login. It closes when `SessionVault.invalidations` emits, except when the file picker's time runs out (5.8).
- **Login interrupted by a lock**: `lockCount` changes with every `invalidate()` and is noted when asking for biometrics. If it is different at the end, the key is erased and the user has to authenticate again.
- **Data access**: everything goes through `SecureDataAccess.transaction { … }`, which opens the DB, exposes the repositories inside the block and closes it at the end. No connection is kept between calls. Room entities, DAOs and `SecureDatabase` are `internal` to `core-storage`.

### 5.5 Authentication block

`SecurityAuthBlock` is the only authentication form, with four modes: `SETUP_NEW`, `LOGIN`, `CHANGE_SECURITY` and `CRITICAL_ACTION`.

- **No third-party keyboard receives a passphrase**: the Main App and the panel only show their content if vaultBoard is the selected keyboard (6.2).
- Before asking for anything it checks the phone (`RiskGate`, section 11). It is inside the block so that no screen can forget it.
- **No screen asks for the passphrase on its own.** If the action opens the private key, it passes `usesPrivateKey = true`.
- **Passphrase attempts** (`PassphraseAttempts`): 3 free ones, then waits of 30 s, 1, 5 and 15 min. Data is never deleted. The attempt is counted before checking it, and a correct one resets the count. The wait uses the time since the phone was turned on, not the clock or settings that adb can change, and starts over after a restart. The form shows how many were incorrect, so that the owner knows if someone tried.

`ConfirmAction` is the only path for actions that are confirmed first, such as deleting, exporting or muting an alert: warning → button → `CRITICAL_ACTION` → action.

### 5.6 Biometrics

- In Low, the system prompt opens directly. If it is cancelled, a button allows trying again; it does not open again on its own.
- In Medium and High, the form shows a loading state while Argon2id runs, and then opens the prompt.

### 5.7 Inactivity times

`SessionGuard` stores the deadline and compares it with the clock on every use, and before extending it: an expired session is never extended. `SessionAlarm` gives the notice in two ways: a timer in the process, exact while the phone is awake, and `AlarmManager`, which may be minutes late, in case the phone sleeps.

The times are changed in Settings → Lock times, with authentication. They are closed lists, without "never". They are stored unencrypted; an invalid value uses the default.

| Time | Options | Default |
| --- | --- | --- |
| Inactivity, with the Main App or the panel open | 1, 2, 5, 10 min | 2 min |
| Keyboard session with the panel closed, in the same app (Low and Medium) | 1, 2, 5, 10 min | 5 min |
| File picker (5.8) | 30 s, 1, 2, 3 min | 1 min |

They do not add up: during a `LockException` only its own limit counts, and inactivity starts from zero on return.

### 5.8 Session invalidation

| Event | Invalidates | Mechanism |
| --- | --- | --- |
| Rotation, theme, language, font size, multi-window, folding | **No** | `android:configChanges`: the activity is not recreated |
| Biometric prompt | **No**, for 1 minute at most | `LockException.BIOMETRICS` |
| System permission dialog (camera) | **No** | It only pauses the activity |
| File picker | **No**, during its time (5.7) | `LockException.PICKER` |
| Home, Recents, screen off or typing in another app during the biometric prompt or the file picker | **Yes, at once** | `LockException.revoke`; it also closes the picker |
| Sharing a QR code | **Yes**, when the chosen app opens | Normal exit: no later step needs the app to stay open |
| Notification shade | **No** | |
| Main App or panel in the background | **Yes, at once** | `installSecureScreen` (`onStop`) |
| Inactivity time over | **Yes** | `SessionGuard.expireIfDue` (5.7) |
| Change of host (Main App ↔ keyboard, or between apps) | **Yes** | `SessionVault.registerHost` |
| Screen off | **Yes** | `ACTION_SCREEN_OFF`. `ProcessLifecycleOwner` is not used: it gives false positives with `BiometricGateActivity` |
| Change of level or passphrase | **Yes** | `SecurityController` |
| Alert the user has not seen, when opening the panel or in a critical action | **Yes** | `RiskMonitor.hasUnseenAlerts` (section 11). The panel stays open and asks to unlock |
| Process death | **Yes** | Nothing persists |

**Single rule**: every activity with sensitive data extends `SecureActivity` and declares `configChanges` and `launchMode="singleTask"`, so there are never two copies with separate logins. The Main App returns to the login; the panel closes. In Low and Medium, closing the panel leaves the keyboard session with its own time.

**Memory cleanup when the session closes**:

- **Keys** are overwritten with zeros.
- **Names of contacts and invitations** are discarded. An operation that ends after the lock does not load them again.
- **What is on screen**: Compose does not redraw in the background and would keep it. `installSecureScreen` allows it for a moment after each lock and draws the screen once without showing it, so that all of it is discarded.
- **Keyboard**: when it hides, the field changes or vaultBoard locks, it overwrites the text it remembered.
- **Limits**: `String` objects and images cannot be overwritten; they are released, and Android frees that memory when it decides to. The process is not restarted, because the keyboard also lives in it. Encrypted text waiting to be inserted is kept. With an accessibility tool active, Compose may keep a copy until the app is opened again.

**Exceptions: only `LockException`.** Every protected screen locks when left. This is the only way to avoid it, with two reasons and always with a limit.

- It is `internal`: features can only use `PickFileButton` and `SecurityAuthBlock`.
- `ArchitectureTest` fails if other code uses it, if another app is opened for a result outside `SecureActivity`, or if an activity does not extend it.
- **Locking also closes the picker**, for any reason, and a late result is discarded.
- **A single picker**: `PickFileButton` always opens Android's own, not the gallery or other apps. Typing in any other app locks.
- **The reason for the lock** is shown on the unlock screen.
- **Known limit**: Home and Recents are detected with `ACTION_CLOSE_SYSTEM_DIALOGS`, which Android does not guarantee on every manufacturer. Without it, the maximum time remains.

### 5.9 Database schema and migrations

- The current schema is **v10**. The schemas are in `core-storage/schemas/`, and a published one is never modified: `SchemaFreezeTest` fails if it changes.
- Every change of tables raises `SecureDatabase.VERSION`, adds its migration to `ALL_MIGRATIONS` and records the new schema. Migrations keep the user's data; there is no destructive fallback.
- `MigrationTest` (on a device, with SQLCipher) takes each earlier version to the current one. Every new migration adds its own case.
- DB_KEY is 256 random bits and is used as SQLCipher's raw key, without deriving it again on every open.
- **Nothing is left behind**: `PRAGMA secure_delete` overwrites what is deleted.

## 6. Keyboard

### 6.1 Base: LatinIME

The keyboard is **LatinIME**, from Android (AOSP), in the version maintained by LineageOS. It lives in `keyboard-latin`; its origin and every change are in `keyboard-latin/UPSTREAM.md`.

- `SecureInputMethodService` (`feature-ime`) extends `LatinIME` and only adds what vaultBoard needs. **Its name must not change**: Android stores it as the enabled keyboard.
- **Suggestion strip**: the padlock opens the crypto panel, in the place of the microphone. "Paste encrypted message" appears next to it when a message is waiting for that app.
- **Prediction**: there are never suggestions, corrections or learning on vaultBoard's screens. It is decided by package, not by what each field declares.
- **Learning**: off by default. If turned on, it is stored in the app's private storage without vaultBoard's encryption, and turning it off deletes it.
- **Clipboard**: no history; only the last copied text is suggested.
- **No links to other services**: no autofill suggestions, voice typing or switching to other keyboards. Android's own keyboard selector cannot be removed.
- **Known limitation**: no gesture typing, which depends on a closed Google library.

### 6.2 Required keyboard

`KeyboardGate` wraps the whole Main App and the crypto panel: if vaultBoard is not the selected keyboard, only the guide to activate it is shown. It is the first step of the setup, before creating a passphrase. If the keyboard is changed with the app open, the content is removed.

Limits: it does not protect against accessibility services or a rooted phone (section 11). Some manufacturers replace the keyboard in password fields.

### 6.3 Keyboard settings and vaultBoard settings

| | Keyboard | vaultBoard |
| --- | --- | --- |
| Opened from | The gear next to the space bar | The Main App |
| Authentication | No | Yes |
| Content | Languages, theme, keys, sound, vibration, correction, suggestions, learning, personal dictionary | Level, passphrase, lock times, alerts and privacy |

The keyboard settings never show or change identity, contacts or the session. The personal dictionary is Android's, and other keyboards can read it; the settings say so.

## 7. Crypto panel

### 7.1 Separate screen and contract with the keyboard

The panel is `CryptoPanelActivity` (`feature-cryptopanel`): full screen, with its own task, outside Recents and with `FLAG_SECURE`. It closes and forgets everything when it goes to the background. Any keyboard only needs:

1. A button that calls `CryptoPanel.open(context, hostPackage)`.
2. To insert `CryptoPanel.pendingInsertion` when the source app gets the field back. This is automatic for 2 s after the panel closes.
3. If the insertion could not be confirmed, to show "Paste encrypted message" only in that app, until it is used or another message is encrypted.

The pending text lives in memory and does not go through the system clipboard. The panel reads the clipboard each time it opens, without a permanent listener. Files do not go through the keyboard or the clipboard (section 14).

### 7.2 States of the panel

- **`Loading`**: authentication, clipboard reading, identification and decryption.
- **`Init`**: choose a contact, write and encrypt. A notice explains why the copied message was not opened: own, already read, out of sync, altered, from another version or from an unknown sender. If the contact's first message is missing (section 8), a notice replaces the form.
- **`Reply`**: the contact and the message, read-only, with Reply and Close. Both clear the clipboard.

### 7.3 `CryptoPanelController`

It connects the clipboard, `SecureDataAccess` and `MessageEngine`, without cryptographic logic or direct DB access. Reading identifies, decrypts and stores the progress in a single transaction. An encrypted message that is never sent does not put the recipient out of sync (4.1).

### 7.4 Typing in the panel

The fields use the vaultBoard keyboard itself, with autocorrection off. Typing counts as activity. Enter never sends; sending always needs a button.

## 8. QR exchange

One person creates an invitation (`CreateQrScreen`) and the other answers with a response (`ScanQrScreen`). `QrHandshake` contains the rules, without Android or Keystore, so that `QrHandshakeTest` can test both people and alter each part of the codes. `HandshakeCompletionController` connects them to the DB.

The QR code is not secret. The risk is that whoever controls the chat changes it or resends an old one.

- **Single use**: each invitation is stored with the exact content of its QR code and its ephemeral keys. The first valid response deletes it in the same transaction that saves the contact. A response to an invitation that was used, cancelled or made by someone else is rejected.
- **Expiry**: 15 minutes, 1 hour, 24 hours (default) or 7 days. The date and duration travel in the QR code, but **the inviter's copy decides**. The responder only checks them as an early warning, with 5 minutes of tolerance between clocks.
- **Ephemeral keys**: each side adds a new X25519 pair to its long-term one. The session comes from the four agreements between both people's keys (`QrKeyExchange`). Once the ephemeral keys are deleted, stealing a private key later does not open what was already sent, even with the QR codes and the messages.
- **Seal**: the response carries 16 bytes of HMAC, with a key only the two of them have, over the invitation as received and the response itself. If someone changed anything, it is rejected. An incorrect seal **does not use up** the invitation.
- **First message (only Post-quantum)**: the seal warns the inviter, but the responder cannot know whether their copy of the ML-KEM key was changed. That is why the responder **cannot write** until opening the inviter's first message, which proves that the invitation arrived intact. When renewing there is no wait: the previous session is still used (4.1). It does not replace the security code: an impostor who changes both codes can also send that message.

| Code | Standard | Post-quantum |
| --- | --- | --- |
| Invitation | 75 bytes | 1,259 bytes |
| Response | 99 bytes | 1,187 bytes |

How it works in the app:

- The whole exchange can be done remotely, sharing or downloading the codes. Sharing locks the app; the exchange continues later with Scan QR. Contacts shows the pending invitations.
- The code is read before authenticating. It is public, and this way there are no keys in memory while a picture is chosen.
- Scanning the same invitation again, before it expires, returns **the same response**, in case it was lost.
- Scanning an existing contact (same public key and type) renews its session and keeps the verification.

**Not covered**: both codes being replaced from the start, which only the security code detects (section 4); and an invitation forged with the real public key of a new contact, before their first message arrives. Whoever made it cannot read anything, but the exchange has to be repeated.

## 9. Post-quantum protection

Protects messages that someone stores today to decrypt them in the future with a quantum computer.

- **Hybrid**: X25519 + ML-KEM-768 (FIPS 203, BouncyCastle). Both have to be broken. HKDF combines both secrets and includes a digest of the two complete codes.
- **Exchange**: the inviter sends an ML-KEM key (1,184 bytes) and the responder returns the encapsulated secret (1,088 bytes).
- **Ephemeral key**: a new pair per invitation, deleted when it is completed, cancelled or expired. It is always random, never derived from the X25519 identity: whoever broke X25519 would also get it.
- **A single QR code**: 117 modules per side, with minimum redundancy. The image uses at least 10 px per module, to survive the compression of chats. With still images, `QrImage` retries at several sizes, because ZXing fails with dense codes at some of them.
- **Messages** keep their format and size. AES-256 and HMAC-SHA256 already resist.
- **Limits**: it does not protect if the session keys are stolen from the phone, nor messages with Standard contacts, nor against someone who already had a quantum computer **during** the exchange, since the seal relies on X25519.

## 10. Privacy

| Area | Mechanism |
| --- | --- |
| Screenshots and recording | `FLAG_SECURE` always in the Main App, the biometric prompt and the panel. In the keyboard, by default only on vaultBoard's screens and in password fields (`CapturePolicy`), since blocking always would prevent capturing any app. Settings → Privacy allows always blocking |
| Recents | The thumbnail does not show the content, because of `FLAG_SECURE` |
| Third-party accessibility | Android 14+: `setAccessibilityDataSensitive`, so that only services declared as accessibility tools can read. On every version, active third-party services raise an alert (section 11). They cannot be blocked completely |
| Overlays and tapjacking | `setHideOverlayWindows` in the Main App, the panel and the biometric prompt, with `filterTouchesWhenObscured` as a backup. Not applied to the everyday keyboard |
| Autofill | The Main App and the panel are excluded |
| Passphrase | Only with the vaultBoard keyboard selected (6.2) |
| Prediction | Off on every vaultBoard screen; learning off by default (6.1) |
| Clipboard | Received text cannot be selected or copied. The ciphertext is cleared when closing or replying |
| Background | Immediate lock (5.8) |
| Network | `INTERNET` and `ACCESS_NETWORK_STATE` are removed from the manifest, in case a library asks for them |
| Backups | `allowBackup=false`, and `dataExtractionRules` excludes everything, including transfer between devices |

## 11. Local risk detection

Local detection, without Internet or Play Integrity, of conditions that compromise the app. The logic is in `core-ids`.

| Alert | Signals |
| --- | --- |
| Root | `su` binaries, mounts of Magisk/KernelSU/APatch and their packages |
| App being modified | Frida, Xposed/LSPosed or Substrate in the process's libraries, threads or classes |
| Debugger | `Debug.isDebuggerConnected`, `TracerPid`, and a debuggable app in a release build |
| Unofficial version | The certificate's SHA-256 is not the official one (`OFFICIAL_SIGNATURE`) |
| Emulator | `Build.HARDWARE` and `Build.PRODUCT` |
| Accessibility | One alert per active third-party service; preinstalled ones do not count |

Not used: Frida's ports, which require `INTERNET`; `test-keys`, a false positive on custom ROMs; or the overlay permission, which many preinstalled apps have.

**Reaction**

1. It scans on every unlock, during setup, when opening the panel and in every critical action. There is no continuous monitoring.
2. If there are alerts that are not muted, unlocking lists them and requires **confirming with the fingerprint or the phone's PIN**. An on-screen confirmation would not be enough: an accessibility service could answer for the user. The system prompt repeats what was detected, so that it is not confused with the unlock.
3. It is asked **on every unlock while the risk is still present**.
4. With the session open, an alert the user has not seen invalidates it (5.8).

**Settings → Alerts** lists everything ever detected, with a switch for each alert. Nothing can be muted in advance. An alert that disappears and returns keeps its switch; for accessibility, only if the app has the same signature. **Muting requires authentication**; turning an alert back on does not.

**Stored data**: unencrypted, because it is read before unlocking: type, dates, whether it is muted and, for accessibility, the service's name and its app's signature. If it cannot be read, nothing is considered muted.

**Debug builds**: debugger, emulator and signature start muted. To simulate detections, which are forgotten when the process ends:

```bash
adb shell am start -n com.vaultboard.app/.RiskSimulationActivity --es risks TAMPERING,EMULATOR
```

**Limits**: an attacker with full control of the phone can evade the detection, and a check that fails does not count as a detection. It raises the cost and warns the user; it guarantees nothing.

## 12. Why there is no panic button

Erasing everything from Settings, after authenticating, would do the same as clearing the app's storage in Android's settings or uninstalling it. It would add no protection of its own, so it is not included.

## 13. Shared UI

The screens use the components in `core-ui`, so that they look and behave alike:

- **`MenuScreen`**: the only frame for screens, with title, description and blocks.
- **Fields**: `VaultTextField`, `PassphraseField` and `SelectField`.
- **Validation** (`FieldValidation`): the action button is always enabled. Pressing it validates every field and shows each error under its own, updated live until corrected. The rules live outside the UI, with tests.
- **Actions and states**: primary, secondary and destructive buttons; errors, always with a way out; loading and empty states.
- **Texts** (`core-i18n`): every visible text is in `strings.xml`. Adding a language means adding `values-xx/`. `Throwable.userMessage()` is the only step from exception to message: `e.message` is never shown.

## 14. Encrypted files

A file travels as a **`.vltb` attachment** in any chat. It does not go through the keyboard or the clipboard.

**Format v1** (`VltbFile`, `FileCipher`):

```
"VLTB" | version (1) | envelope length (2) | SK1 envelope | body in 64 KiB blocks
```

- **Envelope**: an SK1 message (version 3) with the file's random key, its name, type and compression (0, reserved). It uses one ratchet step. Pasted as text, it is rejected without using its key.
- **Body**: AES-256-GCM per block. The nonce is the position and the last-block mark, which is safe because each key encrypts a single file. It detects altered, moved or missing blocks.
- **Limit**: 100 MB per file, without compression. Photo metadata is not removed: it travels encrypted to the contact.
- **Quantum resistance**: the body always resists. The key travels with the protection of the contact's session: it resists with Post-quantum, not with Standard.
- **How long it can be opened**: until it is saved in the vault, it depends on the contact and the limits in 4.1. Deleting the contact makes it impossible; the app warns about it.

**Sending**: panel → Attach file → Encrypt and share. It is encrypted as it is read, into a temporary copy with a random name, and the source app opens; if it does not accept files, the share menu.

**Receiving**: from the chat, with "Open with" or Share, or from Vault → Open file. The encrypted file is copied on arrival, because the permission is temporary, and processed after unlocking. Up to 5 wait in order of arrival. A new one never removes another, because any app can send them.

## 15. Vault

Received files and texts, with a filter by contact.

- **Texts** are stored in the DB. Save to vault, on the received message, is the only chance: a message is decrypted once.
- **Files** keep their body encrypted, as it arrived, in `noBackupFilesDir/vault/`; the key goes in the DB. A decrypted version is never written to disk, except when exporting.
- **On arrival**, every block is authenticated before saving, and the item and the ratchet are stored in the same transaction. Opening the same attachment again leads to the saved item.
- **Viewer**: images, text (up to 1 MB) and PDF, in memory. The type is decided by the content. Full screen is a layer in the same window, not a dialog, to keep the screen's protections.
- **Sender's data**: the name is limited to 200 characters and, if long, cut in the middle, so that the extension is always visible. The declared type is not used.
- **Exporting and deleting** use `ConfirmAction` (5.5). The exported copy in Downloads is not encrypted, and the app warns about it.
- **High**: the passphrase is asked on entering, and the key lives while the view is open.
- **Deleting a contact** does not delete what was saved, which keeps the contact's name.

## 16. Project structure

Dependencies go in one direction: `app → feature-* → core-session / core-ui → core-domain ← core-storage`, and `core-messaging → core-domain + core-crypto + core-format`. Only `core-session` uses `core-storage` and `core-keystore`, except for `app`, which creates the DB. **No feature depends on another**, with one exception: `feature-ime` opens the panel through `CryptoPanel` (7.1).

| Module | Content |
| --- | --- |
| `app` | `VaultBoardApplication`, `MainActivity` and navigation |
| `core-crypto` (JVM) | X25519, ML-KEM, HKDF, ratchet, AEAD, security code |
| `core-format` (JVM) | SK1 messages, `.vltb` files and QR codes |
| `core-domain` (JVM) | Models and repository contracts |
| `core-messaging` (JVM) | `MessageEngine`, ratchet strategies and message content |
| `core-keystore` | Android Keystore and biometrics |
| `core-storage` | Room + SQLCipher, repositories and passphrase envelopes |
| `core-ids` | Risk detection and alerts |
| `core-session` | Session, authentication, locking, data access and file picker |
| `core-ui`, `core-i18n` | Theme, components and visible texts |
| `feature-onboarding`, `feature-auth` | Setup and login |
| `feature-contacts` | Contacts, verification and QR exchange |
| `feature-cryptopanel` | Crypto panel |
| `feature-vault` | Vault, viewer and file reception |
| `feature-settings` | Settings, alerts and About |
| `feature-ime` | Connects LatinIME with vaultBoard |
| `keyboard-latin` | LatinIME (AOSP / LineageOS code, Java and C++) |
| `build-logic` | Gradle convention plugins. `gradle/libs.versions.toml` is the only source of versions |

### 16.1 Adding a feature

1. **Data**: the model and its repository in `core-domain`, exposed in `SecureTransaction`. In `core-storage`, the entity, the DAO, the implementation and **a migration** (5.9).
2. **Pure logic**: its own JVM module, or `core-messaging` if it travels as a message.
3. **UI**: a `feature-*` module that accesses data only through `SecureDataAccess` and exposes its `MainDestination`.
4. **Connect it** in `MainActivity` and in `app`'s dependencies. If it has to open from the keyboard, it is a separate screen launched by a button (7.1).

## 17. Threats and protections

| Threat | Protection | Section |
| --- | --- | --- |
| The messaging app or the network reads the content | End-to-end encryption, one key per message | 4 |
| Someone replaces the QR codes | Security code compared by voice or in person | 4 |
| Altered, repeated or old QR code | Single-use invitations, with expiry and a sealed response | 8 |
| Private key stolen later | Ephemeral keys per exchange | 8 |
| Messages stored for a future quantum computer | X25519 + ML-KEM-768 in Post-quantum contacts | 9 |
| The app's data is copied | SQLCipher, and keys that need this phone's Keystore | 5.1 |
| Guessing the passphrase | Argon2id, Keystore key and growing waits | 5.1, 5.5 |
| Someone picks up the unlocked phone | Immediate lock when leaving, inactivity times and authentication for critical actions | 5.2, 5.8 |
| Another app captures the screen or covers it | `FLAG_SECURE` and hidden overlays | 10 |
| Another keyboard reads what is typed | vaultBoard keyboard required | 6.2 |
| Root, instrumentation or accessibility services | Alerts confirmed on every unlock; they can be evaded | 11 |
| Data leaves over the network or in backups | No network permission; backups disabled | 10 |
