#!/usr/bin/env bash
# Creates a release signing key and prints the four GitHub secrets the CI workflow reads.
# Keep the .jks file and passwords somewhere safe: every future update must be signed with it.
set -euo pipefail
OUT=${1:-nigun-release.jks}
read -rsp "Keystore password: " PASS; echo
keytool -genkeypair -v -keystore "$OUT" -alias nigun -keyalg RSA -keysize 4096 -validity 10000 \
  -storepass "$PASS" -keypass "$PASS" -dname "CN=Nigun Studio"
echo
echo "Add these repository secrets (Settings > Secrets and variables > Actions), or run with gh:"
echo "  gh secret set NIGUN_KEYSTORE_BASE64 < <(base64 -w0 $OUT)"
echo "  gh secret set NIGUN_KEYSTORE_PASSWORD   # enter the password"
echo "  gh secret set NIGUN_KEY_ALIAS --body nigun"
echo "  gh secret set NIGUN_KEY_PASSWORD        # same password"
