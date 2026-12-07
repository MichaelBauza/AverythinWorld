#!/usr/bin/env bash
# Sign an APK with the private key.   tools/sign-apk.sh in.apk out.apk
#
# APK_KEY holds the private keystore as base64 text. It lives in the repository's Actions secrets and nowhere in these files.
# (The keystore's own password is not a secret: whoever has the keystore text has the key.)
#
# The game used to be signed with app/debug.keystore, which anyone can read here. The old key vouches for the new one
# ("key rotation"), so phones with Android 9 or later accept the change as an ordinary update and keep their saves. After that they
# refuse anything signed with the old key alone. Android 7 and 8 don't know about rotation and still go by the old key.
set -euo pipefail
in=$1; out=$2
[ -n "${APK_KEY:-}" ] || { echo "The APK_KEY secret is missing, so nothing was signed."; exit 1; }
tools=$(ls -d "$ANDROID_HOME"/build-tools/[0-9]* | grep -E '/[0-9.]+$' | sort -V | tail -1)
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
(umask 077; printf %s "$APK_KEY" | tr -d ' \r\n\t' | base64 -d > "$tmp/new.p12")
old=(--ks app/debug.keystore --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android)
new=(--ks "$tmp/new.p12" --ks-type PKCS12 --ks-key-alias averythin --ks-pass pass:averythin)
"$tools/apksigner" rotate --out "$tmp/lineage" --old-signer "${old[@]}" --new-signer "${new[@]}"
"$tools/apksigner" sign "${old[@]}" --next-signer "${new[@]}" --lineage "$tmp/lineage" --rotation-min-sdk-version 28 --out "$out" "$in"

want=$(keytool -exportcert -keystore "$tmp/new.p12" -storepass averythin -alias averythin 2>/dev/null | sha256sum | cut -d' ' -f1)
"$tools/apksigner" verify --min-sdk-version 28 --print-certs "$out" | tee "$tmp/certs"
grep -q "$want" "$tmp/certs" || { echo "The APK does not carry the private key."; exit 1; }
echo "Signed with the private key $want"
