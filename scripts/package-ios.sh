#!/usr/bin/env bash
set -euo pipefail
archive=${1:?archive path required}
out=${2:?output path required}
app="$archive/Products/Applications/ReMesh.app"
test -d "$app"
/usr/libexec/PlistBuddy -c 'Print CFBundleIdentifier' "$app/Info.plist" | grep -Fx 'ru.mesh.expressive.ios'
/usr/libexec/PlistBuddy -c 'Print CFBundleShortVersionString' "$app/Info.plist" | grep -Fx "$MESH_VERSION_NAME"
/usr/libexec/PlistBuddy -c 'Print CFBundleVersion' "$app/Info.plist" | grep -Fx "$MESH_VERSION_CODE"
exe=$(/usr/libexec/PlistBuddy -c 'Print CFBundleExecutable' "$app/Info.plist")
test -f "$app/$exe"
test "$(lipo -archs "$app/$exe")" = arm64
xcrun vtool -show-build "$app/$exe" | grep -E 'platform IOS([[:space:]]|$)'
test -f "$app/Assets.car"
# Static Kotlin framework is linked into the executable. Reject accidental unembedded frameworks.
if otool -L "$app/$exe" | grep -q '@rpath/ComposeApp.framework'; then echo 'ComposeApp must be static or embedded'; exit 1; fi
# An ad-hoc signature from the linker is not a distribution signature; remove it if present.
if codesign -dv "$app" >/dev/null 2>&1; then codesign --remove-signature "$app"; fi
out=$(python3 -c 'import os,sys;print(os.path.abspath(sys.argv[1]))' "$out")
mkdir -p "$(dirname "$out")"
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
mkdir -p "$work/Payload"
ditto "$app" "$work/Payload/ReMesh.app"
rm -f "$out"
(cd "$work" && /usr/bin/zip -qry "$out" Payload)
unzip -tq "$out"
python3 - "$out" "$MESH_VERSION_NAME" "$MESH_VERSION_CODE" <<'PY'
import sys, zipfile, plistlib
with zipfile.ZipFile(sys.argv[1]) as z:
    p='Payload/ReMesh.app/'
    names=set(z.namelist())
    info=plistlib.loads(z.read(p+'Info.plist'))
    assert info['CFBundleIdentifier']=='ru.mesh.expressive.ios'
    assert info['CFBundleShortVersionString']==sys.argv[2]
    assert info['CFBundleVersion']==sys.argv[3]
    assert p+info['CFBundleExecutable'] in names
    assert p+'Assets.car' in names
    assert p+'embedded.mobileprovision' not in names
    assert all(not name.startswith(p+'_CodeSignature/') for name in names)
    print('IPA structure validated')
PY
shasum -a 256 "$out"
