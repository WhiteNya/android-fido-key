# Design Spec: Android USB-C + NFC FIDO2 Security Key (`dev.antigravity.fidokey`)

## 1. Intent & Positioning
Turn a rooted Xiaomi phone (`24053PY09C` / Android 16 / KernelSU, native `CONFIG_USB_CONFIGFS_F_HID=y`, NFC HCE) into a daily-use USB-C + NFC dual-interface FIDO2 / Passkey + U2F hardware security key with password-protected encrypted backup support.

## 2. Scope
### Goals
- **FIDO2 / CTAP 2.1**: Support Passkey registration (`MakeCredential`), authentication (`GetAssertion`, `GetNextAssertion`), device info (`GetInfo`), PIN management & verification (`ClientPIN` protocols v1 & v2), credential management (`CredentialManagement`), `Reset`, and `Selection`.
- **U2F / CTAP1 Compatibility**: Support legacy U2F `Register`, `Authenticate`, and `Version`.
- **USB-C Interface (CTAPHID)**: Dynamically attach `hid.fido` (FIDO Usage Page `0xF1D0`, 64-byte reports) under `/config/usb_gadget/g1` via KernelSU `su` without disturbing `ffs.adb`. Provide one-tap toggle in the app UI and Quick Settings Tile; clean detach restores normal USB state.
- **NFC Interface (HCE)**: Expose standard FIDO AID `A0000006472F0001` via `HostApduService` with extended/chained APDU and `61 XX` / `GET RESPONSE` support.
- **Encrypted Key Vault & Backup**:
  - Generate ES256 (`secp256r1`) keypairs in software, store locally encrypted with AES-256-GCM using an `AndroidKeyStore` master key.
  - Export/import password-protected backup files using PBKDF2-HMAC-SHA256 (210,000 iterations) + AES-256-GCM.
- **Daily UX & Approval**: BiometricPrompt user presence confirmation per MakeCredential/GetAssertion/Reset; in-app Passkey list, search, delete, PIN setup/change, and audit log.

### Non-Goals
- No OATH-TOTP, OpenPGP, or PIV smart card emulation.
- No hardware-backed attestation certificate (uses standard Self-Attestation `packed`).

### Anti-Goals
- Never disable device-wide SELinux (`Enforcing`). KernelSU `su` (`u:r:ksu:s0`) runs `app_process` (`HidgRelayMain`) for binary-safe `/dev/hidg0` I/O.
- Never store private keys in plaintext, and never break ADB / charging / normal USB on gadget disable.

## 3. Architecture
Pure Kotlin single Android app split into five modules:
1. `protocol` (pure Kotlin, JVM-testable): `Cbor`, `CtapCrypto`, `CtapModels`, `CredentialStore`, `ClientPinHandler`, `Ctap2Processor`, `U2fProcessor`, `CtapHidFramer`, `NfcApduHandler`.
2. `vault`: `BackupManager`, `EncryptedVaultStore`.
3. `transport/usb`: `FidoHidDescriptor`, `UsbGadgetController`, `HidgRelayMain`, `HidgBridge`, `UsbFidoService`.
4. `transport/nfc`: `FidoHceService`.
5. `ui`: `UserPresenceCoordinator`, `ApprovalActivity`, `MainActivity` (Jetpack Compose Material 3, Traditional Chinese), `UsbFidoTileService`.
