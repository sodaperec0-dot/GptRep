# Build and sideload ReMesh on iPhone from Windows

## 1. Build test artifacts, without publishing a release

1. Open **Actions → ReMesh iOS unsigned IPA** and select a successful run for `codex/remesh-aurora-alpha-08`.
2. Download `ReMesh-iOS-Beta-unsigned` from the run's **Artifacts** section and extract it. It contains `ReMesh-Aurora-Beta.ipa` and `SHA256SUMS.txt`.
3. In PowerShell, run `Get-FileHash -Algorithm SHA256 -LiteralPath .\ReMesh-Aurora-Beta.ipa` and compare the hash with `SHA256SUMS.txt`.
4. Sign the IPA on your own device with AltStore Classic or SideStore. This build contains the app only. WidgetKit, Live Activities and their signing requirements are pending integration and device testing.

## 2. AltStore Classic (official)

Follow https://faq.altstore.io/altstore-classic/how-to-install-altstore-windows and https://altstore.io/ for current Windows installation instructions. Install required Apple software from Apple where specified; use official AltServer and your own Apple ID. Connect the iPhone over USB, trust the computer, install AltStore Classic through AltServer. Enable Developer Mode on iPhone only if iOS prompts/requires it (Settings → Privacy & Security → Developer Mode; follow system prompts). Do not use unknown signing sites or other people's certificates.

On iPhone, save the extracted **ReMesh-Aurora-Beta.ipa** in Files. With AltServer running and the phone connected to the same network or USB as required, open AltStore → My Apps → `+` → select IPA. Follow the app's Apple ID signing prompts. Unsigned IPA alone will not launch. If iOS asks to trust your own signing identity, use its system settings. No JIT or jailbreak is required by the intended Compose/Kotlin Native build. Personal/free signing is usually valid for seven days and subject to active-app/App ID limits; refresh before expiry.

## 3. SideStore (alternative)

Official setup guide: https://docs.sidestore.io/docs/installation/prerequisites.html and https://docs.sidestore.io/docs/installation/install.html . Follow the current Windows setup including initial pairing/installation and required local VPN configuration. Keep Apple ID and pairing file private. After setup/initial refresh, open SideStore → My Apps → `+` → choose `ReMesh-Aurora-Beta.ipa` from Files. Keep the required local VPN enabled during install, update and refresh. Use the official guide if labels differ. Avoid running simultaneous conflicting app signing tools.

## 4. Updating and recovery

Save your existing Android recovery code from Settings → General → ReMesh ID recovery. Do not send it to anybody: it grants access to the account. After iOS app opens, choose restore, paste/type the recovery code in the masked field, verify ID and role, confirm. Compare plan, friends and balance with Android. No new server account is necessary. ReMesh ID is separate from MESH account authorization.

For a new build, download the new IPA, import it into the same signing tool with the same Apple ID and effective bundle identity. Refresh/resign before expiry rather than deleting the app. Free-signing tools may alter effective bundle IDs; do not assume data will persist if the signing identity changes. Keep the recovery code safely backed up. App Store/TestFlight require a separate approved Apple Developer signing and distribution flow; not provided in this unsigned CI.
