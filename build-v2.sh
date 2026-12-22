#!/bin/bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_SDK_ROOT:-$ROOT/toolchain/sdk}"
BT=$SDK/build-tools/36.0.0
AJ=$SDK/platforms/android-36/android.jar
P=$ROOT/native-v2
O=$P/obj
rm -rf "$O"; mkdir -p "$O/compiled" "$O/gen" "$O/classes" "$O/dex"
cd "$P"
"$BT/aapt2" compile --dir res -o "$O/compiled/res.zip"
"$BT/aapt2" link -o "$O/unsigned.apk" -I "$AJ" --manifest AndroidManifest.xml \
  --java "$O/gen" --min-sdk-version 26 --target-sdk-version 35 \
  --version-code 6 --version-name 2.3.0 --replace-version "$O/compiled/res.zip"
find src "$O/gen" -name '*.java' > "$O/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 -Xlint:deprecation -classpath "$AJ" -d "$O/classes" @"$O/sources.txt"
"$BT/d8" --release --min-api 26 --lib "$AJ" --output "$O/dex" $(find "$O/classes" -name '*.class')
cd "$O/dex" && zip -q -X "$O/unsigned.apk" classes.dex && cd "$O"
"$BT/zipalign" -p -f 4 unsigned.apk aligned.apk
KS=$ROOT/keystore/appplayground-release.jks
PW=$ROOT/keystore/keystore.pass
export APG_KS_PASS="$(head -n1 "$PW")"
OUT="$ROOT/AppPlayground-ZFold8Ultra-v2.3.0-native.apk"
"$BT/apksigner" sign --ks "$KS" --ks-key-alias appplayground --ks-pass "env:APG_KS_PASS" --key-pass "env:APG_KS_PASS" \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out "$OUT" aligned.apk
echo BUILD_V2_OK
ls -lh "$OUT"
