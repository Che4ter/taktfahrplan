#!/usr/bin/env bash
# Checks what a release on GitHub really holds, draft or published. It changes nothing there.
#
# Usage: tools/check_release.sh VERSION [RUN]
#
# VERSION  such as 0.3.2 or 0.5.0-beta.1
# RUN      id of the workflow run that builds it. The script waits for it and stops if a job failed.
#
# The files land in build/release-VERSION. Needs ANDROID_HOME with build-tools, jq and gh, for a draft with write access.
set -euo pipefail

fail() {
    echo "check_release.sh: $*" >&2
    exit 1
}

[[ $# == 1 || $# == 2 ]] || fail "usage: tools/check_release.sh VERSION [RUN]"
version=$1 run=${2:-}
[[ $version =~ ^[0-9]+(\.[0-9]+)+(-beta\.[0-9]+)?$ ]] || fail "$version is not a version"

root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
property() { sed -n "s/^taktfahrplan\.releases\.$1=//p" "$root/gradle.properties"; }
api=repos/$(property repository)
sdk=${ANDROID_HOME:?set ANDROID_HOME to the Android SDK}
tools=$(find "$sdk/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)
[[ -x $tools/apksigner && -x $tools/aapt2 && -x $tools/zipalign ]] || fail "no build-tools in $sdk"

if [[ -n $run ]]; then
    until [[ $(gh api "$api/actions/runs/$run" --jq .status) == completed ]]; do sleep 20; done
    gh api "$api/actions/runs/$run/jobs?per_page=100" --jq '.jobs[] | [.conclusion, .name] | @tsv'
    [[ $(gh api "$api/actions/runs/$run" --jq .conclusion) == success ]] || fail "run $run failed"
fi

# A draft has no tag yet, so it is only in the list.
release=$(gh api "$api/releases?per_page=100" | jq --arg tag "v$version" 'map(select(.tag_name == $tag)) | first // empty')
[[ -n $release ]] || fail "there is no release v$version, or this account may not see the draft"

if [[ -n $run ]]; then
    built=$(gh api "$api/actions/runs/$run" --jq .head_sha)
    [[ $(jq -r .target_commitish <<<"$release") == "$built" ]] || fail "the release is not from commit $built of run $run"
fi

# Phones without the switch for test versions would get it otherwise.
[[ $version == *-beta.* ]] && is_test=true || is_test=false
[[ $(jq .prerelease <<<"$release") == "$is_test" ]] || fail "only test versions must be a pre-release"

output=$root/build/release-$version
rm -rf "$output" && mkdir -p "$output"
for name in taktfahrplan.apk latest.json; do
    id=$(jq --arg name "$name" '.assets[] | select(.name == $name) | .id' <<<"$release")
    [[ -n $id ]] || fail "the release has no $name"
    gh api -H "Accept: application/octet-stream" "$api/releases/assets/$id" >"$output/$name"
done
apk=$output/taktfahrplan.apk

# what, expected, found
same() { [[ -n $2 && $2 == "$3" ]] || fail "$1 is ${3:-missing} instead of ${2:-something}"; }
told() { jq -r "$1" "$output/latest.json"; }

report=$("$tools/apksigner" verify --print-certs "$apk") || fail "the signature is not valid"
same "the certificate" "$(property certificate)" "$(sed -n 's/^.*certificate SHA-256 digest: //p' <<<"$report" | sort -u)"
badging=$("$tools/aapt2" dump badging "$apk") || fail "taktfahrplan.apk is not an APK"
attribute() { sed -n "1s/^package:.* $1='\([^']*\)'.*/\1/p" <<<"$badging"; }
same "the version of the APK" "$version" "$(attribute versionName)"
same "the version in latest.json" "$version" "$(told .versionName)"
same "the version code in latest.json" "$(attribute versionCode)" "$(told .versionCode)"
same "the size in latest.json" "$(wc -c <"$apk" | tr -d ' ')" "$(told .size)"
same "the hash in latest.json" "$(sha256sum "$apk" | cut -d' ' -f1)" "$(told .sha256)"
"$tools/zipalign" -c -P 16 4 "$apk" || fail "the APK is not aligned to 16 KB pages"

cat <<TEXT

Version $version ($(told .versionCode)), $(told .size) bytes, $(jq -r 'if .draft then "draft" else "published" end' <<<"$release")
Certificate, version, size, hash and alignment are right.

$(told .notes.en)
TEXT
if [[ $(jq .draft <<<"$release") == true ]]; then
    $is_test && kind=--prerelease || kind=--latest
    printf '\nPublish it with:\n\ngh release edit %q --draft=false %s --repo %q\n' "v$version" "$kind" "${api#repos/}"
fi
