#!/usr/bin/env bash
set -euo pipefail

if [[ $# != 2 ]]; then
  echo "Usage: bash scripts/sign-debug-apk.sh <input.apk> <output.apk>" >&2
  exit 2
fi
if [[ -z "${SPOR_DEBUG_KEYSTORE_B64:-}" ]]; then
  echo "The SPOR_DEBUG_KEYSTORE_B64 signing secret is missing. See docs/validation.md." >&2
  exit 1
fi

tools="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/35.0.0"
fingerprint=a8ad7d41d59807ab9619df0c6951ac13b6d6cec54f26d1e13c9a1a3903eb7118
umask 077
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
printf '%s' "$SPOR_DEBUG_KEYSTORE_B64" | base64 --decode > "$work/spor-debug.p12"
unset SPOR_DEBUG_KEYSTORE_B64

"$tools/apksigner" sign \
  --ks "$work/spor-debug.p12" --ks-type PKCS12 --ks-key-alias spor-debug \
  --ks-pass pass:android --key-pass pass:android --v4-signing-enabled false \
  --out "$work/spor-debug.apk" "$1"
certificate=$("$tools/apksigner" verify --verbose --print-certs "$work/spor-debug.apk")
if ! grep -Fxq "Number of signers: 1" <<< "$certificate" ||
   ! grep -Fxq "Signer #1 certificate SHA-256 digest: $fingerprint" <<< "$certificate"; then
  echo "The APK signer does not match the installed Spor debug certificate." >&2
  exit 1
fi

"$tools/zipalign" -c 4 "$work/spor-debug.apk"
mkdir -p "$(dirname "$2")"
mv -- "$work/spor-debug.apk" "$2"
printf 'Verified Spor debug signing certificate %s\n' "$fingerprint"
