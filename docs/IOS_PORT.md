# ReMesh Aurora — iOS port, stage 1 + partial server-backed functionality

Baseline: Android 3.0.10 (49), Aurora ID Recovery. No old Android screen was rewritten; server and signing configuration were not modified. This is a development snapshot, not a stable release and not an already-built IPA.

## Architecture

- `shared/src/commonMain/kotlin` holds the same source files compiled by Android and the new Kotlin Multiplatform build: dashboard layout codec, HEX validation, account/plan model, credential validation and canonical recovery invite. Android's existing Gradle plugin/compiler are unchanged; its main source set includes these files directly, avoiding Kotlin metadata and Android plugin migration risks. `shared` is a real KMP module with JVM, iosArm64, iosSimulatorArm64 targets in the isolated `ios` build. This is deliberately a transitional arrangement, not full Android KMP conversion.
- `ios/composeApp`: Compose Multiplatform interface and Ktor API client; common code is compiled for JVM tests and iOS. Ktor Darwin is the iOS transport. Existing server `/v1/register`, `/v1/me`, `/v1/social`, `/v1/assist`, `/v1/admin` contracts are used directly. ReMesh credential is a bearer token, never sent as a query or fragment. No separate database, economy or AI key.
- `ios/iosApp`: XcodeGen project, SwiftUI/UIKit host, Keychain (device-only, non-synchronizing, when unlocked) and UserDefaults for nonsecret appearance. Existing Android logo is used as the iOS icon. No custom entitlements, push notifications, App Groups, background fetch or widget extension yet.
- Toolchain isolated from Android: JDK 17, Gradle 8.14.3, Kotlin 2.2.21, Compose Multiplatform 1.9.3, Ktor 3.3.2, Xcode 26.0.1 on `macos-15` ARM64. Kotlin/Xcode/Gradle matrix: https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html ; Compose: https://kotlinlang.org/docs/multiplatform/compose-compatibility-and-versioning.html ; runner: https://github.com/actions/runner-images/blob/main/images/macos/macos-15-arm64-Readme.md . This is a selected candidate toolchain, not a successful build result.

## What is implemented in source, but not yet verified on a device

| Area | State |
| --- | --- |
| ReMesh ID | Restore by code/canonical invitation, confirm server ID and role, Keychain persistence, create an account only after confirmation, show recovery code with warning, logout locally. |
| Account | Existing ID, roles, plans, server quota, blocked-state display. Authorized admin overview read only; server enforces access. |
| Social | Fetch overview, edit alias/privacy, list friends and requests, request/accept/remove friend. |
| Gifts / NFT | Read server inventory, incoming gifts, prices and catalog. No purchase, send, accept, recycle or showcase mutations in iOS yet. |
| Test economy | Balance/history, daily reward, subscription bonus, promo redemption, existing server feature flags; do not confuse test coins with payments. |
| AI | Confirmed request, Pro/Flash selection, server quota, last six message pairs sent as context; current conversation only in RAM, no diary access, no background execution. |
| Aurora | Compose tabs, system safe areas and keyboard handling, persisted dark/light switch, HEX accent and translucent card toggle. This is a basic shared-style UI, not native iOS Liquid Glass, and not full UI Studio. |
| CI | Workflow for unsigned ARM64 IPA and coordinated Android build; optional release only via explicitly enabled manual dispatch. |

## Remaining work / blockers

1. **First macOS compilation and actual sideload**: the provided archive contains no iOS build outputs. The current environment is Linux and cannot run Xcode or reach Gradle's distribution endpoint. No actual IPA or APK was produced in this session. Run the new workflows and fix any compiler/runtime errors before declaring stage 2 completed.
2. **MESH authorization and diary**: Android OAuthManager is coupled to Android custom tabs, dynamically registered Android-specific OAuth clients and encrypted preferences. Existing Android registration credentials are not duplicated into iOS. Need to establish an authorized iOS/native OAuth client and redirect contract, then port PKCE/state, system authentication session, code exchange, MESH token refresh, account/profile selection and the real schedule/marks/homework repository. Separate ReMesh ID is not MESH authorization. No fabricated data or login UI. No teacher role is claimed without provider-confirmed permissions.
3. **Shared networking/models**: Android still uses existing Retrofit/Gson/OkHttp, while iOS uses Ktor. Extract the verified DTO mappings and transport interfaces incrementally; preserve Android compatibility and existing session storage semantics. Shared visual components should be migrated after platform-dependent dependencies are isolated.
4. **Social/market**: add typed DTOs, detail and public media, moderation/report/block and gift actions. Persist transaction operation IDs per account before requests; retry the same intent with the same idempotency key, never silently retry a new purchase after a timeout.
5. **UI Studio**: shared presets, dashboard/dock editors, per-card style, photos/video native picker and decoder, iOS-native glass where supported, haptics, navigation/gestures, accessibility and motion preferences. Shared dashboard codec is already extracted; the diary UI is not ported.
6. **WidgetKit**: build a separate extension after real diary storage is available. App Groups may be unavailable with a free personal signing profile; test SideStore/AltStore without the extension first, use an approved provisioning configuration for the widget build. Do not pretend widget works if it only has static data.
7. **Security**: MESH session refresh and secure token storage require implementation, full privacy/log review, real-device verification. ReMesh ID is a server bearer credential; server rejection is displayed, no automatic replacement. On iOS screen capture cannot be prevented reliably; recovery code is only shown explicitly.
8. **Performance**: no Android or iOS performance improvement claimed. Measure cold start, memory, animation frame time and energy on physical hardware after successful compilation. Current Ktor client is reused during composition; static framework linked into app; no video or blur pipeline added until measured.
9. No VPS change, economic migration, owner transfer, live account request, GitHub push or publication was performed.

## Tests and next checkpoint

- `kotlinc` compiled the new pure shared source and `scripts/shared-smoke.kt`, then executed the JAR. Assertions passed for valid recovery, invalid/lookalike URL rejection, HEX validation, layout round-trip and role permission checks.
- Python version script verified base 3.0.10 / 49 and run number 123 -> 100123; YAML parsed and shell snippets passed `bash -n`.
- KMP tests in `shared/src/commonTest`, and Ktor MockEngine tests in `ios/composeApp/src/commonTest` are prepared for CI, not executed here. Android Gradle invocation failed fetching Gradle 9.6.1 (`UnknownHostException: services.gradle.org`), before project compilation. Existing recovery build log from the first supplied archive confirms that version was previously used, so it was not changed.
- No physical iPhone, simulator, real server, release key or APK/IPA signing test was run. Use a test account and check restored ID, profile, wallet and subscription against Android before mutations. Avoid real gifts/coins while testing. Validate reboot/login persistence and logout account isolation, then compare both builds. Build is green only after GitHub Actions reports success.
