# Build and sideload ReMesh on iPhone from Windows

## 1. Build test artifacts, without publishing a release

This source archive has no compiled `ReMesh.ipa`. Back up your repository first. Use the supplied Git patch against the exact original source tree, or copy the complete updated source tree into a new development checkout (do not replace `.git` or signing files; remove the moved old `DashboardLayout.kt` and `VipMember` definition by applying the patch). The old `gradlew` is normalized to LF for GitHub Actions. Preserve Android signing secrets `MESH_KEYSTORE_B64` and `MESH_KEYSTORE_PASSWORD` exactly.

1. Push changes to `redesign/ui-v2` in your GitHub repository. A push affecting relevant source automatically runs **ReMesh Android and iOS**. On other branches, use Actions → ReMesh Android and iOS → Run workflow with `publish_release` **false** (the workflow must already exist on the default branch for manual dispatch to appear). Do not change the default branch just to launch a test; use the automatic branch push if possible.
2. Wait for the `android` and `ios` jobs to be green. If an error occurs, open the failed step and save its log. No release is created on a push or a dispatch with publication disabled.
3. In Actions → completed run → Artifacts, download `ReMesh-Android-test` and `ReMesh-iOS-unsigned`; unzip them. The first contains `ReMesh.apk` and `signature.txt` (`release` or `debug`); debug-signed APK cannot update an installed release-signed APK. The second contains `ReMesh.ipa`, unsigned. Keep your current Android installation and recovery code; do not uninstall to force an incompatible update.
4. A standalone **ReMesh iOS unsigned IPA** manual run can build just IPA, once the workflow is dispatchable. Its build number may differ from a coordinated run; for matched APK/IPA use the combined workflow.
5. Stable publishing is restricted to a manual combined workflow on `redesign/ui-v2` with `publish_release=true`, only after both builds succeed and the APK uses the original release key. It creates a release with `ReMesh.apk`, `ReMesh.ipa`, and `mesh-expressive.apk` (legacy Android updater). Never enable publication for an unverified iOS port. Existing version tags are not overwritten.

## 2. AltStore Classic (official)

Follow https://faq.altstore.io/altstore-classic/how-to-install-altstore-windows and https://altstore.io/ for current Windows installation instructions. Install required Apple software from Apple where specified; use official AltServer and your own Apple ID. Connect the iPhone over USB, trust the computer, install AltStore Classic through AltServer. Enable Developer Mode on iPhone only if iOS prompts/requires it (Settings → Privacy & Security → Developer Mode; follow system prompts). Do not use unknown signing sites or other people's certificates.

On iPhone, save the extracted **ReMesh.ipa** in Files. With AltServer running and the phone connected to the same network or USB as required, open AltStore → My Apps → `+` → select IPA. Follow the app's Apple ID signing prompts. Unsigned IPA alone will not launch. If iOS asks to trust your own signing identity, use its system settings. No JIT or jailbreak is required by the intended Compose/Kotlin Native build. Personal/free signing is usually valid for seven days and subject to active-app/App ID limits; refresh before expiry.

## 3. SideStore (alternative)

Official setup guide: https://docs.sidestore.io/docs/installation/prerequisites.html and https://docs.sidestore.io/docs/installation/install.html . Follow the current Windows setup including initial pairing/installation and required local VPN configuration. Keep Apple ID and pairing file private. After setup/initial refresh, open SideStore → My Apps → `+` → choose `ReMesh.ipa` from Files. Keep the required local VPN enabled during install, update and refresh. Use the official guide if labels differ. Avoid running simultaneous conflicting app signing tools.

## 4. Updating and recovery

Save your existing Android recovery code from Settings → General → ReMesh ID recovery. Do not send it to anybody: it grants access to the account. After iOS app opens, choose restore, paste/type the recovery code in the masked field, verify ID and role, confirm. Compare plan, friends and balance with Android. No new server account is necessary. ReMesh ID is separate from MESH account authorization.

For a new build, download the new IPA, import it into the same signing tool with the same Apple ID and effective bundle identity. Refresh/resign before expiry rather than deleting the app. Free-signing tools may alter effective bundle IDs; do not assume data will persist if the signing identity changes. Keep the recovery code safely backed up. App Store/TestFlight require a separate approved Apple Developer signing and distribution flow; not provided in this unsigned CI.
