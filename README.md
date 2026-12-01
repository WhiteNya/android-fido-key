# Android FIDO2 Security Key (USB-C + NFC)

[繁體中文 (README_ZH.md)](./README_ZH.md) | [简体中文 (README_ZH_CN.md)](./README_ZH_CN.md)

> **🤖 AI-Developed Project Notice**
>
> This repository—including its CTAP 2.1 / U2F protocol engine, CBOR codec, encrypted vault, Root ConfigFS USB-HID transport, NFC HCE service, Jetpack Compose UI, and unit tests—was **designed and developed by AI** (Google Antigravity / Gemini) through interactive human-in-the-loop engineering and verified on real Android hardware (Xiaomi Civi 4 Pro / Android 16 / KernelSU), Windows 11, Linux, and iPhone Safari NFC.
>
> Please audit the source code and read [SECURITY.md](./SECURITY.md) before relying on it for high-value accounts.

---

**A practical alternative to the YubiKey 5C NFC** — turn an Android phone into a **daily-use USB-C + NFC FIDO2 / Passkey + U2F hardware security key** in pure Kotlin—with **no custom kernel compilation** required on devices with `CONFIG_USB_CONFIGFS_F_HID=y`, **SELinux kept `Enforcing`**, and **password-protected encrypted backups**.

## Replace Your YubiKey 5C NFC

Like a YubiKey 5C NFC, this app gives you **both USB-C and NFC** FIDO2 / Passkey + U2F authentication—and it works with the same sites (Google, Microsoft, Meta, X, Discord, Telegram…), Windows 11, Linux, and iPhone Safari NFC. Extras: PIN-protected, **password-encrypted backup/restore**, no extra hardware to carry or lose.

> Honest caveat: a YubiKey keeps secrets in a dedicated secure element; this app keeps them in an AndroidKeyStore-encrypted vault on a rooted phone (USB mode). Set a FIDO2 PIN and read [SECURITY.md](./SECURITY.md) to decide if that fits your threat model.

## Features

- **FIDO2 / CTAP 2.1 + Legacy U2F**
  - `MakeCredential` (discoverable Passkeys & non-resident credentials, `excludeList`, ES256 / P-256)
  - `GetAssertion` & `GetNextAssertion` (multi-account support)
  - `ClientPIN` (PIN/UV Auth Protocol v1 & v2, retry lockouts, PIN set/change)
  - `CredentialManagement` (enumerate RPs, enumerate credentials, delete credentials)
  - `Reset` & `Selection`, plus U2F (`Register`, `Authenticate`, `Version`)
- **USB-C CTAPHID Transport (Root / KernelSU / Magisk)**
  - Dynamically attaches a standard `hid.fido` (`0xF1D0`, 64-byte reports) function to `/config/usb_gadget/g1` while **preserving ADB and normal charging/MTP** when disabled
  - Keeps **SELinux `Enforcing`** by running a tiny binary relay (`HidgRelayMain`) via `su` + `app_process`
  - **Automatic replug recovery**: inode/rdev watchdog + `USB_STATE` listener reopens `/dev/hidg0` when switching between PCs
  - Asynchronous `CTAPHID_CBOR` & `CTAPHID_CANCEL` handling with `CTAPHID_KEEPALIVE` (`UPNEEDED`)
- **NFC HCE Transport (No Root Required)**
  - Exposes FIDO AID `A0000006472F0001` via `HostApduService` with command chaining (`CLA 0x90` / `0x80`) and ISO 7816-4 `61 XX` + `GET RESPONSE` segmentation
  - **Lock-screen tap support**: works when the screen is turned on without requiring prior phone unlock (`android:requireDeviceUnlock="false"`)
  - **Foreground card-emulation-only mode**: disables NFC reader polling while the app is in foreground so tapping an iPhone does not accidentally trigger Apple Pay
- **Encrypted Vault & Portable Backups**
  - Local `vault.enc` encrypted with **AES-256-GCM** using an `AndroidKeyStore` master key
  - Password-protected backup export/import using **PBKDF2-HMAC-SHA256** (210,000 iterations) + **AES-256-GCM**
- **UX, Themes & Haptics**
  - `BiometricPrompt` confirmation for USB-C actions and vault reset; optional **USB-C no-biometric auto-approve** so it works while the phone is locked or screen-off (`Reset` still requires biometrics; setting a FIDO2 PIN is strongly recommended)
  - Instant unlocked-screen NFC tap confirmation
  - **Sound & Haptics Studio**: 5 synthesized sound presets (Apple Pay, Crystal Tap, Soft Chord, Cyber Pulse, Silent), 0–100% media volume, 4 linear-motor haptic tiers, one-tap test
  - **Dual UI styles**: authentic **Miuix (HyperOS)** via [`miuix`](https://github.com/compose-miuix-ui/miuix) or **Material 3** with Monet dynamic colors, switchable in Settings
  - **Real Liquid Glass floating nav bar** via [`Kyant0/AndroidLiquidGlass`](https://github.com/Kyant0/AndroidLiquidGlass) (AGSL lens refraction, chromatic aberration, specular highlight, draggable droplet pill)
  - **Android Predictive Back gesture** support, About page, Key launcher icon, Quick Settings Tile

## Screenshots

| Status | Passkeys | Settings | About |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/status.png" width="200" /> | <img src="docs/screenshots/passkeys_v11.png" width="200" /> | <img src="docs/screenshots/settings.png" width="200" /> | <img src="docs/screenshots/about.png" width="200" /> |

*(Tested with Google, Microsoft, Meta, X, Discord, Telegram, Windows 11, Linux, and iPhone Safari NFC.)*

## Architecture

```mermaid
flowchart LR
    PC["PC / Browser (Windows / Linux / macOS)"] <-->|"USB-C CTAPHID (64B)"| Gadget["ConfigFS hid.fido (/dev/hidg0)"]
    Gadget <-->|"su app_process"| Bridge["HidgRelayMain + HidgBridge"]
    Bridge --> Framer["CtapHidFramer"]

    PhoneReader["iPhone / Android / NFC Reader"] <-->|"13.56 MHz ISO-DEP (A0000006472F0001)"| HCE["FidoHceService"]
    HCE --> Apdu["NfcApduHandler"]

    Framer --> Engine["Ctap2Processor + U2fProcessor + ClientPinHandler"]
    Apdu --> Engine

    Engine <-->|"ES256 Sign / Keys / PIN"| Vault["EncryptedVaultStore (AES-256-GCM + AndroidKeyStore)"]
    Engine <-->|"UP / UV"| Bio["UserPresenceCoordinator (BiometricPrompt / NFC Tap)"]
    Vault <-->|"PBKDF2 + AES-256-GCM"| Backup["BackupManager (.json)"]
```

## Comparison with Similar GitHub Projects

| Project | USB-C (`/dev/hidg0` ConfigFS) | NFC HCE (`A0000006472F0001`) | Encrypted Backup | Status / Scope |
| :--- | :---: | :---: | :---: | :--- |
| **`paulo-raca/android-fido-authenticator` (`rauth-android`)** | Partial / requires custom transport | Partial / experimental | No (KeyStore-bound) | Library-focused; older architecture |
| **`token2/FIDO2_Bridge` / `librekeycompanion`** | Host mode (talks *to* external keys) | Reader mode | N/A | Companion / client bridge, not an emulator |
| **`Yubico/yubikit-android`** | Host mode (talks *to* YubiKeys) | Reader mode | N/A | Official client SDK for YubiKeys |
| **This Project (`android-fido-key`)** | **Yes (stock GKI kernel + Root, SELinux Enforcing)** | **Yes (works without Root, iOS Safari tested)** | **Yes (PBKDF2 + AES-256-GCM)** | **Standalone daily-use dual-interface app** |

## Requirements

- **Android Version**: Android 10+ (API 29+). Tested on Android 16 (Xiaomi HyperOS, GKI Linux `6.1.138`).
- **For NFC HCE Mode**:
  - Any Android phone with NFC HCE (`android.hardware.nfc.hce`). **No Root required.**
- **For USB-C FIDO2 Mode**:
  - Root access (e.g., **KernelSU** or **Magisk**) so the app can configure `/config/usb_gadget/g1` and relay `/dev/hidg0`.
  - Kernel compiled with `CONFIG_USB_CONFIGFS_F_HID=y` (standard on most modern Android GKI kernels).

## Build & Install

1. Clone the repository and create `local.properties` pointing to your Android SDK:
   ```bash
   echo "sdk.dir=$HOME/Android/Sdk" > local.properties
   ```
2. Install Android SDK Platform 35, then run unit tests and build the debug APK (requires JDK 17):
   ```bash
   ./gradlew :app:testDebugUnitTest :app:assembleDebug
   ```
3. Install onto a connected device:
   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

## Usage Notes

- **Granting Root (USB-C mode)**: Open **KernelSU Manager** (or Magisk) -> Superuser -> enable Root for **FIDO 實體金鑰** (`dev.antigravity.fidokey`), then tap Refresh in the app and toggle **USB-C FIDO2 金鑰模式**.
- **iPhone NFC Tips**:
  - Open this app to the main screen before tapping so foreground card-emulation-only mode suppresses Android's NFC reader polling (prevents triggering Apple Pay on the iPhone).
  - Wait until iPhone Safari displays *"Ready to Scan"* for Security Key, then tap the back NFC antenna area against the top of the iPhone.
  - On **Xiaomi HyperOS**, if NFC taps do not reach the app, check **Settings -> Connection & sharing -> NFC -> Select payment/card app** and ensure it is not locked exclusively to an eSE wallet (`Default route: secure element`).
- **Lock-screen NFC Security**: Because NFC HCE works on the lock screen when the display is woken (`requireDeviceUnlock="false"`), **set a FIDO2 PIN** in the app's **Settings** tab so a lost phone cannot authenticate without your PIN.

## Author & Credits

- **Nya White** — [GitHub @WhiteNya](https://github.com/WhiteNya) · [Telegram @WhiteNya918](https://t.me/WhiteNya918): product design & real-device testing
- **Google Antigravity · Gemini** — AI-driven architecture and implementation
- UI libraries: [Miuix](https://github.com/compose-miuix-ui/miuix), [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)

## License

[MIT License](./LICENSE)
