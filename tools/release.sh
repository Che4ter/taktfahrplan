#!/usr/bin/env bash
# Prepares a release on GitHub from a signed APK. It writes files and prints the command, but publishes nothing.
#
# Usage: tools/release.sh [--previous OLD.apk | --first] APK CHANGELOG [OUTPUT]
#
# APK         app/build/outputs/apk/github/release/app-github-release.apk
# CHANGELOG   CHANGELOG.md with a section "## VERSION" for the version of the APK, at most 2000 characters. A test version
#             such as 0.5.0-beta.1 has the section of the version it leads to, 0.5.0.
# OUTPUT      folder for taktfahrplan.apk, latest.json and notes.md, by default build/release
# --previous  compares with this APK instead of downloading the last release
# --first     there is no release yet, so there is no version to compare with
#
# The certificate always has to be the one in gradle.properties.
#
# Needs ANDROID_HOME with build-tools, curl and jq.
set -euo pipefail

readonly PACKAGE=app.taktfahrplan
readonly UPDATE_PERMISSION=android.permission.REQUEST_INSTALL_PACKAGES
readonly PROCESSOR=arm64-v8a
readonly MAX_NOTES=2000
readonly MAX_SIZE=$((200 * 1024 * 1024))

fail() {
    echo "release.sh: $*" >&2
    exit 1
}

previous=
first=false
while [[ ${1:-} == --* ]]; do
    case $1 in
        --previous) previous=${2:?--previous needs an APK}; shift 2 ;;
        --first) first=true; shift ;;
        *) fail "unknown option $1" ;;
    esac
done
[[ $# == 2 || $# == 3 ]] || fail "usage: tools/release.sh [--previous OLD.apk | --first] APK CHANGELOG [OUTPUT]"
$first && [[ -n $previous ]] && fail "--first and --previous exclude each other"

root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
apk=$1 changelog=$2 output=${3:-$root/build/release}
for file in "$apk" "$changelog" ${previous:+"$previous"}; do [[ -f $file ]] || fail "$file does not exist"; done

repository=$(sed -n 's/^taktfahrplan\.releases\.repository=//p' "$root/gradle.properties")
[[ $repository =~ ^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$ ]] || fail "gradle.properties names no repository"
release_certificate=$(sed -n 's/^taktfahrplan\.releases\.certificate=//p' "$root/gradle.properties")
[[ $release_certificate =~ ^[0-9a-f]{64}$ ]] || fail "gradle.properties names no certificate"
sdk=${ANDROID_HOME:?set ANDROID_HOME to the Android SDK}
tools=$(find "$sdk/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)
[[ -x $tools/apksigner && -x $tools/aapt2 ]] || fail "no build-tools in $sdk"

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

# APK, prints the digest of its only certificate
certificate_of() {
    local report digests
    report=$("$tools/apksigner" verify --print-certs "$1") || fail "the signature of $1 is not valid"
    digests=$(sed -n 's/^.*certificate SHA-256 digest: //p' <<<"$report" | sort -u)
    [[ $digests =~ ^[0-9a-f]{64}$ ]] || fail "$1 must have exactly one certificate"
    echo "$digests"
}

# file with badging, name of the attribute in its first line
attribute() { sed -n "1s/^package:.* $2='\([^']*\)'.*/\1/p" "$1"; }

"$tools/aapt2" dump badging "$apk" >"$work/new" || fail "$apk is not an APK"
certificate=$(certificate_of "$apk")
[[ $certificate == "$release_certificate" ]] ||
    fail "$apk is signed with $certificate, which is not the certificate of the releases, so no phone would install it"
version_code=$(attribute "$work/new" versionCode)
version_name=$(attribute "$work/new" versionName)
min_sdk=$(sed -n "s/^\(minSdkVersion\|sdkVersion\):'\([0-9]*\)'.*/\2/p" "$work/new" | head -1)
size=$(wc -c <"$apk" | tr -d ' ')

package=$(sed -n "1s/^package: name='\([^']*\)'.*/\1/p" "$work/new")
[[ $package == "$PACKAGE" ]] || fail "the package is $package instead of $PACKAGE"
[[ $version_code =~ ^[1-9][0-9]*$ && $min_sdk =~ ^[1-9][0-9]*$ ]] || fail "$apk has no version code or minSdk"
[[ $version_name =~ ^[0-9]{1,3}(\.[0-9]{1,3}){1,3}(-beta\.[0-9]{1,2})?$ ]] || fail "the app does not understand the version name $version_name"
((size <= MAX_SIZE)) || fail "the app loads at most $MAX_SIZE bytes, but $apk has $size"
! grep -q '^application-debuggable' "$work/new" || fail "$apk is a debug build"
grep -q "^uses-permission: name='$UPDATE_PERMISSION'" "$work/new" ||
    fail "$apk cannot update itself, so take the build from assembleGithubRelease"

processors=$(sed -n "s/^native-code: //p" "$work/new")
[[ $processors == "'$PROCESSOR'" ]] ||
    fail "$apk must have libraries for $PROCESSOR alone, but has them for ${processors:-none}"

# From the heading of the version to the next one.
section=${version_name%-beta.*}
awk -v version="$section" '/^## / { inside = $2 == version; next } inside' "$changelog" >"$work/notes"
length=$(jq -Rs 'gsub("^\\s+|\\s+$"; "") | length' "$work/notes")
((length > 0)) || fail "$changelog says nothing about $section"
((length <= MAX_NOTES)) || fail "$changelog has $length characters for $section, the app shows at most $MAX_NOTES"

if ! $first; then
    if [[ -z $previous ]]; then
        previous=$work/previous.apk
        address=https://github.com/$repository/releases/latest/download/taktfahrplan.apk
        curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' --max-filesize "$MAX_SIZE" \
            --output "$previous" "$address" || fail "could not load the last release from $address. Is this the --first one?"
    fi
    "$tools/aapt2" dump badging "$previous" >"$work/old" || fail "$previous is not an APK"
    [[ $(certificate_of "$previous") == "$certificate" ]] ||
        fail "the last release has another certificate, so no phone that has it would install this one"
    old_code=$(attribute "$work/old" versionCode)
    ((version_code > old_code)) || fail "version code $version_code is not higher than $old_code of the last release"
fi

mkdir -p "$output"
cp "$apk" "$output/taktfahrplan.apk"
sha256=$(sha256sum "$output/taktfahrplan.apk" | cut -d' ' -f1)
jq -n --argjson versionCode "$version_code" --arg versionName "$version_name" --argjson minSdk "$min_sdk" \
    --argjson size "$size" --arg sha256 "$sha256" --rawfile en "$work/notes" '
    def trim_all: gsub("^\\s+|\\s+$"; "");
    {$versionCode, $versionName, $minSdk, $size, $sha256, notes: {en: ($en | trim_all)}}
' >"$output/latest.json"
{
    jq -Rsr 'gsub("^\\s+|\\s+$"; "")' "$work/notes"
    printf '\nSHA-256 of taktfahrplan.apk: `%s`\n' "$sha256"
} >"$output/notes.md"

cat <<TEXT
Version $version_name ($version_code), Android API $min_sdk or newer, $size bytes
Certificate $certificate
$($first && echo "No older release to compare the version with." || echo "Newer than the last release.")

Look at $output, then publish it with:

TEXT
# The app builds the address of the APK from the version. It finds pre-releases only for those who want test versions.
[[ $version_name == "$section" ]] && kind=--latest || kind=--prerelease
printf 'gh release create %q --repo %q --title %q --notes-file %q %s %q %q\n' \
    "v$version_name" "$repository" "$version_name" "$output/notes.md" "$kind" "$output/taktfahrplan.apk" "$output/latest.json"
