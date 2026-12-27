#!/usr/bin/env bash
# Signs the release build with the release key and the key history (signing/lineage.bin), so
# phones that have a release signed with the old debug key take it as a normal update.
# Run after ./gradlew test assembleRelease. See SIGNING.md.
#
#   WORKTIME_KEYSTORE=~/worktime-release.jks tools/signRelease.sh [out.apk]
#
# WORKTIME_KEY_ALIAS (default: worktime) picks the key; WORKTIME_KS_PASS holds the keystore
# password, otherwise apksigner asks for it.
set -euo pipefail
cd "$(dirname "$0")/.."

in=app/build/outputs/apk/release/app-release.apk
out=${1:-WorkTime.apk}
lineage=signing/lineage.bin
keystore=${WORKTIME_KEYSTORE:?set WORKTIME_KEYSTORE to the release keystore (see SIGNING.md)}
alias=${WORKTIME_KEY_ALIAS:-worktime}

[ -f "$in" ] || { echo "No $in: run ./gradlew test assembleRelease first." >&2; exit 1; }
[ -f "$lineage" ] || { echo "No $lineage: do the one-time step in SIGNING.md first." >&2; exit 1; }

sdk=$(sed -n 's/^sdk\.dir=//p' local.properties 2>/dev/null || true)
sdk=${sdk:-${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}}
apksigner=$(ls "$sdk"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -n 1)
[ -x "$apksigner" ] || { echo "apksigner not found (sdk.dir in local.properties or ANDROID_HOME)." >&2; exit 1; }

pass=()
[ -n "${WORKTIME_KS_PASS:-}" ] && pass=(--ks-pass env:WORKTIME_KS_PASS)

# minSdk is 28, so the v3 signature is the only one any phone checks; it carries the lineage.
"$apksigner" sign --ks "$keystore" --ks-key-alias "$alias" "${pass[@]}" --lineage "$lineage" \
    --min-sdk-version 28 --rotation-min-sdk-version 28 \
    --v1-signing-enabled false --v2-signing-enabled false \
    --out "$out" "$in"

"$apksigner" verify --min-sdk-version 28 --print-certs "$out" | grep -E 'certificate (DN|SHA-256)'
"$apksigner" lineage --in "$out" --print-certs | grep -E 'Signer #[0-9]+ in lineage certificate (DN|SHA-256)'
echo "Signed: $out"
