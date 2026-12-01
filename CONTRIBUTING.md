# Contributing

Contributions, bug reports, and device compatibility notes (especially KernelSU/Magisk USB ConfigFS behavior across different Android ROMs and kernels) are welcome!

## Development Setup

1. Install **JDK 17** and **Android SDK (API 34)**.
2. Create `local.properties` at the repository root:
   ```properties
   sdk.dir=/path/to/your/Android/Sdk
   ```
3. Run the pure-Kotlin protocol and vault test suite:
   ```bash
   ./gradlew :app:testDebugUnitTest
   ```
4. Build the debug APK:
   ```bash
   ./gradlew :app:assembleDebug
   ```

## Guidelines

- Keep `app/src/main/java/dev/antigravity/fidokey/protocol/` pure Kotlin (no Android framework imports) so all CTAP2/U2F/CBOR/HID/APDU logic stays fast and testable on JVM.
- Add unit tests in `app/src/test/` for any protocol or vault change.
- Never commit `local.properties`, keystores, or real credential backups.
