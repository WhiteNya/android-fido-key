# Security Policy & Architecture Notes

> **AI-Developed Software Notice:** This application was generated and iterated using AI (Google Antigravity / Gemini). Review the cryptographic and transport implementations carefully before trusting it with critical credentials.

## Threat Model & Trade-offs

1. **Software Keys vs. Dedicated Secure Element**
   - Private keys (`secp256r1` / ES256) are generated in software so they can be exported in password-protected backups and restored on another phone.
   - Local storage (`vault.enc`) is encrypted with **AES-256-GCM** using a 256-bit key held inside `AndroidKeyStore`.
   - Exported backups are encrypted with **AES-256-GCM** using a key derived from your backup password via **PBKDF2-HMAC-SHA256** (210,000 iterations, random 16-byte salt, random 12-byte IV).
   - **Trade-off:** Because signing happens in app memory on a rooted device rather than inside an unexportable StrongBox key, a compromised root process or memory dump could theoretically extract keys while unlocked. Use commercial hardware keys (e.g., YubiKey, Titan, Nitrokey) for your highest-value root-of-trust accounts, or use this app as a convenient daily/backup authenticator.

2. **SELinux Remains Enforcing**
   - The USB-C transport never disables SELinux (`setenforce 0` is never used). Instead, `HidgRelayMain` runs in the KernelSU/Magisk root context via `app_process` solely to stream 64-byte HID packets between `/dev/hidg0` and the app's pipe.

3. **Lock-Screen NFC (`requireDeviceUnlock="false"`)**
   - `apduservice.xml` allows NFC HCE transactions when the screen is awake on the lock screen (screen-off HCE is blocked by Android OS/hardware routing).
   - **Always set a FIDO2 PIN** in the app's Settings tab if you rely on lock-screen NFC taps, so possession of an awake locked phone alone cannot complete CTAP2 ceremonies on PIN-aware clients.

4. **Attestation**
   - The authenticator uses standard `packed` **Self-Attestation** (`x5c` is not present). Most consumer services (Google, Microsoft, GitHub, Telegram, Bitwarden, `webauthn.io`) accept self-attestation; strict enterprise policies requiring FIDO MDS hardware attestation will reject it.

## Reporting Security Issues

If you discover a protocol, cryptographic, or privilege-boundary bug, please open a GitHub Security Advisory or an issue with minimal reproduction details.
