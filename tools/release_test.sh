#!/usr/bin/env bash
# Tests release.sh with small APKs and keys that exist only while this runs. Uses no network.
# Needs ANDROID_HOME with build-tools and a platform, keytool and jq.
set -euo pipefail
cd "$(dirname "$0")"
tools=$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)
platform=$(find "$ANDROID_HOME/platforms" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
failures=0

for key in own foreign; do
    keytool -genkeypair -keystore "$work/$key.p12" -storepass test-only -alias test -keyalg EC -validity 36500 \
        -dname "CN=$key test key" 2>/dev/null
done

# The script reads the certificate next to it, so it runs in a copy that names the one of the test.
mkdir -p "$work/repository/tools"
cp release.sh "$work/repository/tools"
release="$work/repository/tools/release.sh"
certificate=$(keytool -exportcert -keystore "$work/own.p12" -storepass test-only -alias test 2>/dev/null | sha256sum | cut -d' ' -f1)
printf 'taktfahrplan.releases.repository=example/app\ntaktfahrplan.releases.certificate=%s\n' "$certificate" \
    >"$work/repository/gradle.properties"

# file, key, versionCode, [package], [permission], [attributes of the application], [processors], [versionName]
apk() {
    local permission=${5-REQUEST_INSTALL_PACKAGES}
    cat >"$work/AndroidManifest.xml" <<XML
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="${4:-app.taktfahrplan}">
    <uses-sdk android:minSdkVersion="34" android:targetSdkVersion="37" />
    <uses-permission android:name="android.permission.$permission" />
    <application android:hasCode="false" ${6:-} />
</manifest>
XML
    "$tools/aapt2" link -I "$platform/android.jar" --manifest "$work/AndroidManifest.xml" \
        --version-code "$3" --version-name "${8:-0.0.$3}" -o "$work/unsigned.apk"
    rm -rf "$work/lib"
    for processor in ${7-arm64-v8a}; do
        mkdir -p "$work/lib/$processor"
        : >"$work/lib/$processor/libtest.so"
        (cd "$work" && zip -q unsigned.apk "lib/$processor/libtest.so")
    done
    "$tools/apksigner" sign --ks "$work/$2.p12" --ks-pass pass:test-only --v4-signing-enabled false \
        --out "$work/$1.apk" "$work/unsigned.apk"
}

# name, expected part of the message, arguments
refuses() {
    local name=$1 expected=$2 message
    shift 2
    rm -rf "$work/out"
    if message=$("$release" "$@" "$work/out" 2>&1); then
        echo "FAILED $name: was accepted"
        failures=$((failures + 1))
    elif [[ $message != *"$expected"* || -e $work/out ]]; then
        echo "FAILED $name: $message"
        failures=$((failures + 1))
    else
        echo "ok $name"
    fi
}

check() {
    if [[ $2 == "$3" ]]; then
        echo "ok $1"
    else
        echo "FAILED $1: expected $3 but was $2"
        failures=$((failures + 1))
    fi
}

apk v5 own 5
apk v6 own 6
apk v7 own 7
apk foreign foreign 6
apk other-package own 6 org.example.other
apk store own 6 app.taktfahrplan INTERNET
apk debug own 6 app.taktfahrplan REQUEST_INSTALL_PACKAGES 'android:debuggable="true"'
apk all-processors own 6 app.taktfahrplan REQUEST_INSTALL_PACKAGES '' 'arm64-v8a x86_64'
apk no-processor own 6 app.taktfahrplan REQUEST_INSTALL_PACKAGES '' ''
apk test own 7 app.taktfahrplan REQUEST_INSTALL_PACKAGES '' arm64-v8a 0.0.7-beta.1
apk candidate own 7 app.taktfahrplan REQUEST_INSTALL_PACKAGES '' arm64-v8a 0.0.7-rc.1
printf '# Changelog\n\n## 0.0.7 (2026-12-28)\n\n- Later\n\n## 0.0.6 (2026-12-27)\n\n- New «map» & "more"\n- Faster\n\n## 0.0.5\n\n- Old\n' >"$work/changelog"
printf '## 0.0.60\n\n- Other\n\n## 0.0.6\n\n## 0.0.5\n\n- Old\n' >"$work/empty"
{ printf '## 0.0.6\n'; head -c 2001 /dev/zero | tr '\0' x; } >"$work/long"
notes=("$work/changelog")

refuses olderVersion "not higher than 6" --previous "$work/v6.apk" "$work/v5.apk" "${notes[@]}"
refuses sameVersion "not higher than 6" --previous "$work/v6.apk" "$work/v6.apk" "${notes[@]}"
refuses otherKey "not the certificate of the releases" --previous "$work/v5.apk" "$work/foreign.apk" "${notes[@]}"
refuses otherKeyOnFirst "not the certificate of the releases" --first "$work/foreign.apk" "${notes[@]}"
refuses previousWithOtherKey "the last release has another certificate" --previous "$work/foreign.apk" "$work/v7.apk" "${notes[@]}"
refuses otherPackage "org.example.other" --first "$work/other-package.apk" "${notes[@]}"
refuses unsigned "signature" --first "$work/unsigned.apk" "${notes[@]}"
refuses storeBuild "cannot update itself" --first "$work/store.apk" "${notes[@]}"
refuses debugBuild "debug build" --first "$work/debug.apk" "${notes[@]}"
refuses otherProcessors "x86_64" --first "$work/all-processors.apk" "${notes[@]}"
refuses noLibraries "has them for none" --first "$work/no-processor.apk" "${notes[@]}"
refuses noNotes "says nothing about 0.0.6" --first "$work/v6.apk" "$work/empty"
refuses otherVersionName "does not understand the version name 0.0.7-rc.1" --first "$work/candidate.apk" "${notes[@]}"
refuses longNotes "2001 characters" --first "$work/v6.apk" "$work/long"

output=$("$release" --previous "$work/v5.apk" "$work/v6.apk" "${notes[@]}" "$work/out")
check describesTheApk "$(jq -c '[.versionCode, .versionName, .minSdk]' "$work/out/latest.json")" '[6,"0.0.6",34]'
check size "$(jq .size "$work/out/latest.json")" "$(wc -c <"$work/v6.apk" | tr -d ' ')"
check hash "$(jq -r .sha256 "$work/out/latest.json")" "$(sha256sum "$work/v6.apk" | cut -d' ' -f1)"
check notes "$(jq -c .notes "$work/out/latest.json")" '{"en":"- New «map» & \"more\"\n- Faster"}'
check apk "$(cmp "$work/v6.apk" "$work/out/taktfahrplan.apk" && echo same)" same
check command "$(grep -c '^gh release create v0.0.6 .*taktfahrplan.apk .*latest.json$' <<<"$output")" 1

rm -rf "$work/out"
output=$("$release" --previous "$work/v6.apk" "$work/test.apk" "${notes[@]}" "$work/out")
check testVersion "$(jq -c '[.versionName, .notes.en]' "$work/out/latest.json")" '["0.0.7-beta.1","- Later"]'
check testVersionIsPrerelease "$(grep -c '^gh release create v0.0.7-beta.1 .* --prerelease ' <<<"$output")" 1

printf 'taktfahrplan.releases.repository=example/app\n' >"$work/repository/gradle.properties"
refuses noCertificateNamed "names no certificate" --first "$work/v6.apk" "${notes[@]}"

((failures == 0)) || { echo "$failures failed"; exit 1; }
