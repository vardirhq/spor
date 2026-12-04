#!/usr/bin/env bash
set -euo pipefail

if [[ $# != 1 ]]; then
  echo "Usage: bash scripts/check-debug-apk.sh <app-debug.apk>" >&2
  exit 2
fi

# SHA-256 of the public debug key in app/debug-keystore.b64. A mismatch means the APK would not
# install as an update of earlier spor-debug builds.
fingerprint=6d059d180a411259fbff42f372066dbc85ceb0eba39565442e805d7aae06200a
tools="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/35.0.0"
certificate=$("$tools/apksigner" verify --verbose --print-certs "$1")
if ! grep -Fxq "Number of signers: 1" <<< "$certificate" ||
   ! grep -Fxq "Signer #1 certificate SHA-256 digest: $fingerprint" <<< "$certificate"; then
  echo "The APK is not signed with the Spor public debug key." >&2
  exit 1
fi
printf 'Verified Spor debug signing certificate %s\n' "$fingerprint"
