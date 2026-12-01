# Android FIDO2 實體安全金鑰（USB-C + NFC 雙介面）

[English Documentation (README.md)](./README.md)

> **🤖 AI 開發聲明（AI-Developed Project Notice）**
>
> 本專案（包含 CTAP 2.1 / U2F 協定引擎、CBOR 編解碼、加密金鑰庫、Root ConfigFS USB-HID 橋接、NFC HCE 服務、Jetpack Compose 介面與所有單元測試）**完全由 AI（Google Antigravity / Gemini）主導設計與撰寫**，並透過真機互動實測驗證（小米 Civi 4 Pro / Android 16 / KernelSU，搭配 Windows 11、Linux 與 iPhone Safari NFC）。
>
> 在用於重要或高價值帳號前，請先審閱原始碼並閱讀 [SECURITY.md](./SECURITY.md) 以了解安全邊界。

---

將現有的 Android 手機直接變成一把**日常可用的 USB-C + NFC 雙介面 FIDO2 / Passkey + U2F 實體安全金鑰**。全專案以純 Kotlin 撰寫，**免重編核心**（支援原生 `CONFIG_USB_CONFIGFS_F_HID=y` 的 GKI 核心）、**全程維持 SELinux `Enforcing`**，並支援**密碼保護的加密備份與換機還原**。

## 核心功能

- **完整 FIDO2 / CTAP 2.1 ＋ 傳統 U2F 向下相容**
  - `MakeCredential`（支援 Passkeys 可探索憑證與非駐留憑證、`excludeList`、ES256 / P-256）
  - `GetAssertion` 與 `GetNextAssertion`（支援同網域多帳號選擇）
  - `ClientPIN`（支援 PIN/UV Auth Protocol v1 & v2、錯誤次數鎖定保護、設定與變更 PIN）
  - `CredentialManagement`（支援桌面系統或瀏覽器管理、列舉、刪除憑證）
  - `Reset`、`Selection`，以及 U2F (`Register`、`Authenticate`、`Version`)
- **USB-C CTAPHID 介面（需 Root：KernelSU / Magisk）**
  - 動態在 `/config/usb_gadget/g1` 掛載標準 FIDO HID 裝置（Usage Page `0xF1D0`、64-byte 封包），停用時完整卸載且**保留 ADB 與正常充電／傳檔功能**
  - **不關閉 SELinux**：透過 `su` 執行極輕量的 `app_process` 二進位中繼（`HidgRelayMain`）讀寫 `/dev/hidg0`
  - **拔插自動重連**：內建 inode/rdev 監控與 `USB_STATE` 廣播監聽，跨電腦重插線後自動重新開啟 `/dev/hidg0`
  - 非同步 `CTAPHID_CBOR` 與 `CTAPHID_CANCEL` 處理，並定時發送 `CTAPHID_KEEPALIVE` (`UPNEEDED`)
- **NFC HCE 無線感應介面（免 Root 即可用）**
  - 透過 Android `HostApduService` 註冊標準 FIDO AID `A0000006472F0001`，支援長命令鏈（`CLA 0x90` / `0x80`）與 ISO 7816-4 `61 XX` / `GET RESPONSE` 分段回傳
  - **鎖屏亮屏即可感應**：設定 `android:requireDeviceUnlock="false"`，按亮螢幕不用解鎖即可靠卡
  - **前景純卡片模擬模式**：停留在本 App 主畫面時自動停用讀卡輪詢（`FLAG_READER_DISABLE`），避免把對方的 iPhone 喚醒成 Apple Pay
- **本機加密金鑰庫與可攜式備份**
  - 本機 `vault.enc` 採用 **AES-256-GCM** 加密儲存（主金鑰由 `AndroidKeyStore` 保護）
  - 支援匯出與匯入密碼保護備份檔（**PBKDF2-HMAC-SHA256** 210,000 次迭代 + **AES-256-GCM**）
- **日常操作體驗**
  - USB-C 驗證與重設操作彈出 `BiometricPrompt` 指紋／裝置密碼確認
  - NFC 靠卡通過時播放類 Apple Pay 的合成雙音階媒體音效與線性馬達（`EFFECT_HEAVY_CLICK`）震動回饋
  - Jetpack Compose Material 3 介面（狀態、金鑰管理、設定）＋ 通知欄快速開關（Quick Settings Tile）

## 畫面預覽

| 狀態與環境診斷 | Passkey 金鑰管理 | 設定與加密備份 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/status.png" width="240" alt="狀態與環境診斷" /> | <img src="docs/screenshots/passkeys.png" width="240" alt="Passkey 金鑰管理" /> | <img src="docs/screenshots/settings.png" width="240" alt="設定與加密備份" /> |

*（已實測通過 Google、Microsoft、Meta、X、Discord、Telegram、Windows 11、Linux 與 iPhone Safari NFC。）*

## 系統架構

```mermaid
flowchart LR
    PC["電腦 / 瀏覽器 (Windows / Linux / macOS)"] <-->|"USB-C CTAPHID (64B)"| Gadget["ConfigFS hid.fido (/dev/hidg0)"]
    Gadget <-->|"su app_process"| Bridge["HidgRelayMain + HidgBridge"]
    Bridge --> Framer["CtapHidFramer"]

    PhoneReader["iPhone / Android / NFC 讀卡機"] <-->|"13.56 MHz ISO-DEP (A0000006472F0001)"| HCE["FidoHceService"]
    HCE --> Apdu["NfcApduHandler"]

    Framer --> Engine["Ctap2Processor + U2fProcessor + ClientPinHandler"]
    Apdu --> Engine

    Engine <-->|"ES256 簽章 / 金鑰 / PIN"| Vault["EncryptedVaultStore (AES-256-GCM + AndroidKeyStore)"]
    Engine <-->|"UP / UV 確認"| Bio["UserPresenceCoordinator (BiometricPrompt / 靠卡確認)"]
    Vault <-->|"PBKDF2 + AES-256-GCM"| Backup["BackupManager (.json)"]
```

## 與 GitHub 現有開源專案比較

目前 GitHub 上雖然有數個與 Android FIDO2 相關的開源專案，但定位各不相同，尚未有整合「原生 ConfigFS USB-C + NFC HCE + 可備份加密庫 + 日常管理 UI」的一體化應用：
- `paulo-raca/android-fido-authenticator`（`rauth-android`）：偏重函式庫實作，缺乏現代雙介面（GKI ConfigFS `/dev/hidg0` + iOS 實測相容的 NFC HCE）與可攜式加密備份工具。
- `token2/FIDO2_Bridge` / `librekeycompanion` / `Yubico/yubikit-android`：皆為「主機端／管理端」App，用於讀取外部實體金鑰，而非把手機模擬成金鑰本體。

## 系統需求

- **Android 版本**：Android 10+（API 29+），已於小米 Civi 4 Pro（Android 16 / HyperOS / GKI `6.1.138`）實測通過。
- **使用 NFC HCE 模式**：支援 NFC HCE 的手機即可，**不需 Root**。
- **使用 USB-C FIDO2 模式**：
  - 需具備 Root 權限（**KernelSU** 或 **Magisk**）以掛載 `/config/usb_gadget/g1` 並橋接 `/dev/hidg0`。
  - 手機核心需開啟 `CONFIG_USB_CONFIGFS_F_HID=y`（多數現代 Android GKI 核心預設已開啟）。

## 編譯與安裝

1. 下載專案並設定 `local.properties` 指向你的 Android SDK：
   ```bash
   echo "sdk.dir=$HOME/Android/Sdk" > local.properties
   ```
2. 執行單元測試並編譯 Debug APK（需 JDK 17）：
   ```bash
   ./gradlew :app:testDebugUnitTest :app:assembleDebug
   ```
3. 安裝到已連線的手機：
   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

## 使用說明與注意事項

- **授權 Root（USB-C 模式）**：安裝後請到 **KernelSU 管理器**（或 Magisk）→ 超級使用者 → 允許 **FIDO 實體金鑰**（`dev.antigravity.fidokey`），再回 App 點診斷卡片右上角的重新整理並開啟「USB-C FIDO2 金鑰模式」。
- **iPhone NFC 感應技巧**：
  - 建議先停留在 App 主畫面（前景純卡片模擬模式會暫時關閉 Android 讀卡輪詢，避免觸發 iPhone 的 Apple Pay）。
  - 等 iPhone 瀏覽器出現「請將安全金鑰靠近」掃描視窗後，再將小米背面 NFC 區域貼近 iPhone 頂端。
  - 若在**小米 HyperOS** 碰到 `A0000006472F0001` 無法進入 App，請檢查系統 **設定 → NFC → 選擇刷卡應用程式**，避免預設路由被鎖死在內建安全元件（`Default route: secure element`）。
- **鎖屏感應安全建議**：因已啟用「點亮螢幕即可靠卡（鎖屏可用）」，強烈建議到 App 的 **「設定」分頁設定一組 FIDO2 PIN 碼**，防止手機遺失時被他人點亮螢幕直接通過無 PIN 驗證。

## 授權條款

本專案採用 [MIT License](./LICENSE) 開源授權。
