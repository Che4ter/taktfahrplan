#!/usr/bin/env bash
# Makes the small APKs in resources/apks again. Their keys exist only while this runs.
# Needs ANDROID_HOME with build-tools and a platform, and keytool.
set -euo pipefail
cd "$(dirname "$0")"
tools=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
platform=$(ls -d "$ANDROID_HOME"/platforms/* | sort -V | tail -1)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

for key in own new foreign; do
    keytool -genkeypair -keystore "$work/$key.p12" -storepass test-only -alias test -keyalg EC -validity 36500 \
        -dname "CN=$key test key" 2>/dev/null
done

# name, package, versionCode, minSdk
build() {
    cat >"$work/AndroidManifest.xml" <<XML
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$2">
    <uses-sdk android:minSdkVersion="$4" android:targetSdkVersion="37" />
    <application android:hasCode="false" />
</manifest>
XML
    "$tools/aapt2" link -I "$platform/android.jar" --manifest "$work/AndroidManifest.xml" \
        --version-code "$3" --version-name "0.0.$3" -o "$work/$1"
}
# unsigned, key, signed
sign() {
    "$tools/apksigner" sign --ks "$work/$2.p12" --ks-pass pass:test-only --v4-signing-enabled false \
        --out "resources/apks/$3" "$work/$1"
}

mkdir -p resources/apks
build v5 app.taktfahrplan 5 34
build v6 app.taktfahrplan 6 34
build v6-future app.taktfahrplan 6 99
build v6-other org.example.other 6 34
sign v5 own installed.bin
sign v6 own update.bin
sign v6-future own needs-newer-android.bin
sign v6-other own other-package.bin
sign v6 foreign other-key.bin
# The key changed from own to new, and own agreed.
"$tools/apksigner" rotate --out "$work/lineage" --old-signer --ks "$work/own.p12" --ks-pass pass:test-only \
    --new-signer --ks "$work/new.p12" --ks-pass pass:test-only
for version in 5 6; do
    "$tools/apksigner" sign --ks "$work/own.p12" --ks-pass pass:test-only \
        --next-signer --ks "$work/new.p12" --ks-pass pass:test-only --lineage "$work/lineage" \
        --v4-signing-enabled false --out "resources/apks/changed-key-$version.bin" "$work/v$version"
done
cp "$work/v6" resources/apks/unsigned.bin
# A valid signature block over content that was changed afterwards.
python3 -I - resources/apks/update.bin resources/apks/tampered.bin <<'PY'
import sys
data = bytearray(open(sys.argv[1], "rb").read())
at = data.index(b"AndroidManifest.xml") + len("AndroidManifest.xml") + 200
data[at] ^= 1
open(sys.argv[2], "wb").write(data)
PY
