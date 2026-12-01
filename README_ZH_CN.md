# Android FIDO2 实体安全密钥（USB-C + NFC 双接口）

[English (README.md)](./README.md) | [繁體中文 (README_ZH.md)](./README_ZH.md)

> **🤖 AI 开发声明（AI-Developed Project Notice）**
>
> 本项目（包含 CTAP 2.1 / U2F 协定引擎、CBOR 编解码、加密密钥库、Root ConfigFS USB-HID 桥接、NFC HCE 服务、Jetpack Compose 接口与所有单元测试）**完全由 AI（Google Antigravity / Gemini）主导设计与撰写**，并通过真机交互实测验证（小米 Civi 4 Pro / Android 16 / KernelSU，搭配 Windows 11、Linux 与 iPhone Safari NFC）。
>
> 在用于重要或高价值帐号前，请先审阅原代码并阅读 [SECURITY.md](./SECURITY.md) 以了解安全边界。

---

**可替代 YubiKey 5C NFC 的实用方案**——将现有的 Android 手机直接变成一把**日常可用的 USB-C + NFC 双接口 FIDO2 / Passkey + U2F 实体安全密钥**。全项目以纯 Kotlin 撰写，**免重编内核**（支持原生 `CONFIG_USB_CONFIGFS_F_HID=y` 的 GKI 内核）、**全程维持 SELinux `Enforcing`**，并支持**密码保护的加密备份与换机还原**。

## 取代你的 YubiKey 5C NFC

和 YubiKey 5C NFC 一样，本应用同时提供 **USB-C 与 NFC** 两种 FIDO2 / Passkey + U2F 验证方式，已实测可用于 Google、Microsoft、Meta、X、Discord、Telegram，以及 Windows 11、Linux 与 iPhone Safari NFC。额外优势：支持 PIN、**密码加密备份与换机还原**，不必多带一个硬件。

> 坦白说明：YubiKey 把密钥存放在专用安全芯片；本应用则存放在由 AndroidKeyStore 加密的密钥库，USB 模式还需 Root 手机。请设置 FIDO2 PIN，并阅读 [SECURITY.md](./SECURITY.md) 评估是否符合你的威胁模型。

## 内核功能

- **完整 FIDO2 / CTAP 2.1 ＋ 传统 U2F 向下兼容**
  - `MakeCredential`（支持 Passkeys 可探索凭证与非驻留凭证、`excludeList`、ES256 / P-256）
  - `GetAssertion` 与 `GetNextAssertion`（支持同网域多帐号选择）
  - `ClientPIN`（支持 PIN/UV Auth Protocol v1 & v2、错误次数锁定保护、设置与变更 PIN）
  - `CredentialManagement`（支持桌面系统或浏览器管理、枚举、删除凭证）
  - `Reset`、`Selection`，以及 U2F (`Register`、`Authenticate`、`Version`)
- **USB-C CTAPHID 接口（需 Root：KernelSU / Magisk）**
  - 动态在 `/config/usb_gadget/g1` 挂载标准 FIDO HID 设备（Usage Page `0xF1D0`、64-byte 封包），停用时完整卸载且**保留 ADB 与正常充电／传档功能**
  - **不关闭 SELinux**：通过 `su` 运行极轻量的 `app_process` 二进位中继（`HidgRelayMain`）读写 `/dev/hidg0`
  - **拔插自动重连**：内置 inode/rdev 监控与 `USB_STATE` 广播监听，跨电脑重插线后自动重新打开 `/dev/hidg0`
  - 异步 `CTAPHID_CBOR` 与 `CTAPHID_CANCEL` 处理，并定时发送 `CTAPHID_KEEPALIVE` (`UPNEEDED`)
- **NFC HCE 无线感应接口（免 Root 即可用）**
  - 通过 Android `HostApduService` 注册标准 FIDO AID `A0000006472F0001`，支持长命令链（`CLA 0x90` / `0x80`）与 ISO 7816-4 `61 XX` / `GET RESPONSE` 分段回传
  - **锁屏亮屏即可感应**：设置 `android:requireDeviceUnlock="false"`，按亮屏幕不用解锁即可靠卡
  - **前景纯卡片仿真模式**：停留在本 App 主画面时自动停用读卡轮询（`FLAG_READER_DISABLE`），避免把对方的 iPhone 唤醒成 Apple Pay
- **本机加密密钥库与可携式备份**
  - 本机 `vault.enc` 采用 **AES-256-GCM** 加密保存（主密钥由 `AndroidKeyStore` 保护）
  - 支持导出与导入密码保护备份档（**PBKDF2-HMAC-SHA256** 210,000 次迭代 + **AES-256-GCM**）
- **日常操作、主题与回馈**
  - USB-C 验证与重设弹出 `BiometricPrompt`；可选打开 **USB-C 免生物辨识确认**，锁屏／黑屏也能直接使用（`Reset` 仍需生物辨识，强烈建议搭配 FIDO2 PIN）
  - 亮屏 NFC 靠卡即确认
  - **音效与震动工作室**：5 组合成提示音（Apple Pay、清脆敲击、柔和和弦、赛博脉冲、静音）、0–100% 媒体音量、4 级线性马达震动、一键测试
  - **双接口风格**：原汁原味 **Miuix (HyperOS)**（[`miuix`](https://github.com/compose-miuix-ui/miuix)）与 **Material 3**（Monet 动态取色），可在设置中切换
  - **真・液态玻璃悬浮导览列**（[`Kyant0/AndroidLiquidGlass`](https://github.com/Kyant0/AndroidLiquidGlass)：AGSL 透镜折射、色散、高光、可拖曳水滴胶囊）
  - 支持 **Android 预测性返回手势**、关于页、钥匙启动图标与通知栏快速开关

## 画面预览

| 状态 | Passkey 管理 | 设置 | 关于 |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/status.png" width="200" /> | <img src="docs/screenshots/passkeys_v11.png" width="200" /> | <img src="docs/screenshots/settings.png" width="200" /> | <img src="docs/screenshots/about.png" width="200" /> |

*（已实测通过 Google、Microsoft、Meta、X、Discord、Telegram、Windows 11、Linux 与 iPhone Safari NFC。）*

## 系统架构

```mermaid
flowchart LR
    PC["电脑 / 浏览器 (Windows / Linux / macOS)"] <-->|"USB-C CTAPHID (64B)"| Gadget["ConfigFS hid.fido (/dev/hidg0)"]
    Gadget <-->|"su app_process"| Bridge["HidgRelayMain + HidgBridge"]
    Bridge --> Framer["CtapHidFramer"]

    PhoneReader["iPhone / Android / NFC 读卡机"] <-->|"13.56 MHz ISO-DEP (A0000006472F0001)"| HCE["FidoHceService"]
    HCE --> Apdu["NfcApduHandler"]

    Framer --> Engine["Ctap2Processor + U2fProcessor + ClientPinHandler"]
    Apdu --> Engine

    Engine <-->|"ES256 签章 / 密钥 / PIN"| Vault["EncryptedVaultStore (AES-256-GCM + AndroidKeyStore)"]
    Engine <-->|"UP / UV 确认"| Bio["UserPresenceCoordinator (BiometricPrompt / 靠卡确认)"]
    Vault <-->|"PBKDF2 + AES-256-GCM"| Backup["BackupManager (.json)"]
```

## 与 GitHub 现有开源项目比较

目前 GitHub 上虽然有数个与 Android FIDO2 相关的开源项目，但定位各不相同，尚未有集成「原生 ConfigFS USB-C + NFC HCE + 可备份加密库 + 日常管理 UI」的一体化应用：
- `paulo-raca/android-fido-authenticator`（`rauth-android`）：偏重函数库实作，缺乏现代双接口（GKI ConfigFS `/dev/hidg0` + iOS 实测兼容的 NFC HCE）与可携式加密备份工具。
- `token2/FIDO2_Bridge` / `librekeycompanion` / `Yubico/yubikit-android`：皆为「主机端／管理端」App，用于读取外部实体密钥，而非把手机仿真成密钥本体。

## 系统需求

- **Android 版本**：Android 10+（API 29+），已于小米 Civi 4 Pro（Android 16 / HyperOS / GKI `6.1.138`）实测通过。
- **使用 NFC HCE 模式**：支持 NFC HCE 的手机即可，**不需 Root**。
- **使用 USB-C FIDO2 模式**：
  - 需具备 Root 权限（**KernelSU** 或 **Magisk**）以挂载 `/config/usb_gadget/g1` 并桥接 `/dev/hidg0`。
  - 手机内核需打开 `CONFIG_USB_CONFIGFS_F_HID=y`（多数现代 Android GKI 内核缺省已打开）。

## 编译与安装

1. 下载项目并设置 `local.properties` 指向你的 Android SDK：
   ```bash
   echo "sdk.dir=$HOME/Android/Sdk" > local.properties
   ```
2. 安装 Android SDK Platform 35，运行单元测试并编译 Debug APK（需 JDK 17）：
   ```bash
   ./gradlew :app:testDebugUnitTest :app:assembleDebug
   ```
3. 安装到已连接的手机：
   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

## 使用说明与注意事项

- **授权 Root（USB-C 模式）**：安装后请到 **KernelSU 管理器**（或 Magisk）→ 超级用户 → 允许 **FIDO 实体密钥**（`dev.antigravity.fidokey`），再回 App 点诊断卡片右上角的刷新并打开「USB-C FIDO2 密钥模式」。
- **iPhone NFC 感应技巧**：
  - 建议先停留在 App 主画面（前景纯卡片仿真模式会暂时关闭 Android 读卡轮询，避免触发 iPhone 的 Apple Pay）。
  - 等 iPhone 浏览器出现「请将安全密钥靠近」扫描窗口后，再将小米背面 NFC 区域贴近 iPhone 顶端。
  - 若在**小米 HyperOS** 碰到 `A0000006472F0001` 无法进入 App，请检查系统 **设置 → NFC → 选择刷卡应用程序**，避免缺省路由被锁死在内置安全组件（`Default route: secure element`）。
- **锁屏感应安全建议**：因已激活「点亮屏幕即可靠卡（锁屏可用）」，强烈建议到 App 的 **「设置」分页设置一组 FIDO2 PIN 码**，防止手机遗失时被他人点亮屏幕直接通过无 PIN 验证。

## 作者与开发署名

- **Nya White** — [GitHub @WhiteNya](https://github.com/WhiteNya) · [Telegram @WhiteNya918](https://t.me/WhiteNya918)：产品设计与实机测试
- **Google Antigravity · Gemini** — AI 主导架构设计与实作
- UI 函数库：[Miuix](https://github.com/compose-miuix-ui/miuix)、[AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)

## 授权条款

本项目采用 [MIT License](./LICENSE) 开源授权。
