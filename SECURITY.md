# Security policy

vaultBoard is in beta and has not had an external security audit. Reports from people who review the code are very welcome.

## Reporting a vulnerability

**Do not open a public issue.** Use GitHub's private form: [Report a vulnerability](https://github.com/intoRandom/vaultBoard/security/advisories/new).

Please include:

- What an attacker could achieve, and what they need for it (access to the chat, to the phone, root...).
- The steps or code to reproduce it.
- The version (shown in About), the phone model, the Android version and the security level.

Never send real passphrases, QR codes, security codes or messages. Use test data.

This is a personal project, so there is no guaranteed response time and no paid rewards. Please allow time for a fix before publishing the details. You will be credited in the advisory if you wish.

## Supported versions

Only the latest version receives fixes.

## Scope

Especially interesting:

- Reading or altering messages, files or the vault without the user's authentication.
- Impersonating a contact, or replacing keys without the security code changing.
- Getting keys, the passphrase or decrypted content out of the app: disk, logs, clipboard, screenshots, backups or other apps.
- Making the app accept old, repeated or modified messages, files or QR codes.

Known limits, not considered vulnerabilities by themselves:

- The messaging app knows who writes to whom and when.
- With full control of an unlocked phone (root or malware with equivalent access), content can be read and alerts evaded.
- An unverified contact may be an impostor. The app warns about it but does not prevent writing.
- There is no recovery of a stolen session key until the contact is renewed.
- An invitation forged with a new contact's public key, before their first message arrives, can force the exchange to be repeated. Whoever made it cannot read anything.

Problems in LatinIME that also exist in the original project should be reported there too.
