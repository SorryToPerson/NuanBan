#!/usr/bin/env bash
# Build and sign the family APK locally. No repository signing credentials.
set -euo pipefail
cd "$(dirname "$0")/.."
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-"$HOME/Library/Android/sdk"}}
tools="$sdk/build-tools/${BUILD_TOOLS_VERSION:-36.0.0}"
[[ -x "$tools/apksigner" ]] || { echo "Set ANDROID_HOME and BUILD_TOOLS_VERSION."; exit 1; }
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease "$@"

umask 077
signing="$HOME/.android/family.care"
mkdir -p "$signing" dist
key="$signing/release.p12"
password="$signing/password"
if [[ ! -e "$key" && ! -e "$password" ]]; then
    openssl rand -hex 32 >"$password"
    keytool -genkeypair -alias family-care -dname 'CN=Care Family' -keyalg RSA -keysize 3072 \
        -validity 12000 -storetype PKCS12 -keystore "$key" \
        -storepass:file "$password" -keypass:file "$password"
fi
if [[ ! -f "$key" || ! -f "$password" ]]; then
    echo "Restore the matching signing files under $signing before continuing."
    exit 1
fi
output="dist/Care.apk"
"$tools/apksigner" sign --ks "$key" --ks-key-alias family-care --ks-pass "file:$password" \
    --out "$output" app/build/outputs/apk/release/app-release-unsigned.apk
"$tools/apksigner" verify --verbose "$output"
echo "APK ready at $output"
