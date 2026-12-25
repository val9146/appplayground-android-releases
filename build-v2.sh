#!/bin/bash
set -euo pipefail
ROOT=/workspace/appplayground-android
SDK=$ROOT/toolchain/sdk
BT=$SDK/build-tools/35.0.0
AJ=$SDK/platforms/android-35/android.jar
P=$ROOT/native-v2
O=$P/obj
rm -rf "$O"; mkdir -p "$O/compiled" "$O/gen" "$O/classes" "$O/dex"
cd "$P"
"$BT/aapt2" compile --dir res -o "$O/compiled/res.zip"
"$BT/aapt2" link -o "$O/unsigned.apk" -I "$AJ" --manifest AndroidManifest.xml \
  --java "$O/gen" --min-sdk-version 26 --target-sdk-version 35 \
  --version-code 14 --version-name 2.6.4 --replace-version "$O/compiled/res.zip"
find src "$O/gen" -name '*.java' > "$O/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 -Xlint:deprecation -classpath "$AJ" -d "$O/classes" @"$O/sources.txt"
"$BT/d8" --release --min-api 26 --lib "$AJ" --output "$O/dex" $(find "$O/classes" -name '*.class')
cd "$O/dex" && zip -q -X "$O/unsigned.apk" classes.dex && cd "$O"
"$BT/zipalign" -p -f 4 unsigned.apk aligned.apk
KS=$ROOT/keystore/appplayground-release.jks
PW=$ROOT/keystore/keystore.pass
export APG_KS_PASS="$(head -n1 "$PW")"
OUT="$ROOT/AppPlayground-ZFold8Ultra-v2.6.4-native.apk"
"$BT/apksigner" sign --ks "$KS" --ks-key-alias appplayground --ks-pass "env:APG_KS_PASS" --key-pass "env:APG_KS_PASS" \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out "$OUT" aligned.apk
# Unit tests (pure JVM, org.json): same set as build-v2.ps1
T=$P/test; TO=$T/out; S=$P/src/space/appplayground/app
rm -rf "$TO"; mkdir -p "$TO"
javac -encoding UTF-8 -nowarn -cp "$T/json.jar" -d "$TO" \
  "$S/Models.java" "$S/DisplayText.java" "$S/HealthSources.java" "$S/HealthModel.java" "$S/Offers.java" \
  "$S/UpdateChecker.java" "$S/ReportWatch.java" "$S/SessionPolicy.java" "$S/BiometricPolicy.java" \
  "$S/TravelModel.java" "$S/UnitedModel.java" "$S/ReportDesign.java" "$S/Comments.java" "$S/FoldGrid.java" "$S/ProposalId.java" "$S/ReturnDecisions.java" "$S/AxisLabels.java" "$S/LedgerModel.java" \
  "$T/ParserTest.java" "$T/NotifySessionTest.java" "$T/BiometricTest.java" "$T/TravelTest.java" "$T/UnitedTest.java" "$T/ReportDesignTest.java" "$T/CommentsTest.java" "$T/ShoppedTest.java" "$T/ProposalIdTest.java" "$T/ProposalLayoutTest.java" "$T/ReturnDecisionsTest.java" "$T/ReturnLayoutTest.java" "$T/AxisLabelsTest.java" "$T/LedgerModelTest.java"
for t in ParserTest NotifySessionTest BiometricTest TravelTest UnitedTest ReportDesignTest CommentsTest ShoppedTest ProposalIdTest ProposalLayoutTest ReturnDecisionsTest ReturnLayoutTest AxisLabelsTest LedgerModelTest; do
  java -cp "$TO:$T/json.jar" "space.appplayground.app.$t"
done
echo BUILD_V2_OK
ls -lh "$OUT"
