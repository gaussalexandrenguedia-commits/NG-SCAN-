#!/usr/bin/env bash
# ---------------------------------------------------------------------------
# NG SCAN — assemblage de l'APK sans Android Studio ni Gradle.
#
# Outils requis (voir tools/fetch-toolchain.sh) :
#   - aapt2 (build-tools)          : compilation des ressources + manifeste
#   - android.jar (platform 34)    : API Android
#   - ecj ou javac                 : compilateur Java 8 (pas de toolchain moderne)
#   - d8                           : conversion en DEX
#   - apksigner                    : signature v1/v2/v3
#   - keytool                      : clé de signature
#
# Usage :
#   ./build.sh                 # APK de debug signé (installable)
#   ./build.sh release         # APK release optimisé (R8) — même clé
# ---------------------------------------------------------------------------
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
SRC="$HERE/app/src/main"
OUT="${OUT:-$ROOT/apk}"
BUILD="${BUILD:-$HERE/build}"

# --- localisation des outils ------------------------------------------------
: "${JAVA_HOME:?JAVA_HOME doit pointer vers un JDK 17}"
JAVA="$JAVA_HOME/bin/java"
KEYTOOL="$JAVA_HOME/bin/keytool"

TOOLCHAIN="${TOOLCHAIN:-$ROOT/tools/android-toolchain}"
AAPT2="${AAPT2:-$TOOLCHAIN/aapt2}"
ANDROID_JAR="${ANDROID_JAR:-$TOOLCHAIN/android.jar}"
D8_JAR="${D8_JAR:-$TOOLCHAIN/d8.jar}"
APKSIGNER_JAR="${APKSIGNER_JAR:-$TOOLCHAIN/apksigner.jar}"
ECJ_JAR="${ECJ_JAR:-$TOOLCHAIN/ecj.jar}"

VARIANT="${1:-debug}"
KEYSTORE="${KEYSTORE:-$ROOT/tools/ngscan-release.keystore}"
KS_PASS="${KS_PASS:-ngscan2026}"
KS_ALIAS="${KS_ALIAS:-ngscan}"

for f in "$AAPT2" "$ANDROID_JAR" "$D8_JAR" "$APKSIGNER_JAR"; do
  [ -f "$f" ] || { echo "Outil manquant : $f — lancez tools/fetch-toolchain.sh"; exit 1; }
done

echo "== NG SCAN · assemblage ($VARIANT) =="
rm -rf "$BUILD"
mkdir -p "$BUILD/compiled" "$BUILD/classes" "$BUILD/dex" "$BUILD/gen" "$OUT"

# --- 1. ressources ----------------------------------------------------------
"$AAPT2" compile --dir "$SRC/res" -o "$BUILD/compiled/res.zip"
"$AAPT2" link \
  -o "$BUILD/app.unaligned.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$SRC/AndroidManifest.xml" \
  --java "$BUILD/gen" \
  --min-sdk-version 24 \
  --target-sdk-version 33 \
  --version-code 1 \
  --version-name 1.0.0 \
  "$BUILD/compiled/res.zip"
echo "   ressources OK"

# --- 2. compilation Java ----------------------------------------------------
SOURCES=$(find "$SRC/java" -name "*.java")
if [ -f "$ECJ_JAR" ]; then
  # -cp (et non -bootclasspath) : ecj doit voir java.lang.invoke pour les lambdas,
  # sinon la compilation échoue sur « LambdaMetafactory cannot be resolved ».
  "$JAVA" -jar "$ECJ_JAR" -source 1.8 -target 1.8 -nowarn \
    -cp "$ANDROID_JAR" -d "$BUILD/classes" $SOURCES
else
  "$JAVA_HOME/bin/javac" -source 1.8 -target 1.8 -nowarn -bootclasspath "$ANDROID_JAR" \
    -d "$BUILD/classes" $SOURCES
fi
echo "   java OK ($(find "$BUILD/classes" -name '*.class' | wc -l) classes)"

# --- 3. dex -----------------------------------------------------------------
# Compression des noms de ressources et positions de debug retirées : --release.
# (Pas de R8/reduction ici : l'APK reste lisible et 100 % reproductible avec d8 seul.)
D8_ARGS=(--release --min-api 24 --lib "$ANDROID_JAR" --output "$BUILD/dex")
"$JAVA" -cp "$D8_JAR" com.android.tools.r8.D8 "${D8_ARGS[@]}" $(find "$BUILD/classes" -name "*.class")
echo "   dex OK"

# --- 4. assemblage ----------------------------------------------------------
cd "$BUILD"
cp app.unaligned.apk app.full.apk
python3 - "$BUILD/app.full.apk" "$BUILD/dex" <<'PY'
import sys, zipfile, os
apk, dexdir = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, "a", zipfile.ZIP_DEFLATED) as z:
    for name in os.listdir(dexdir):
        if name.endswith(".dex"):
            z.write(os.path.join(dexdir, name), name)
print("   dex ajouté à l'APK")
PY

# --- 5. signature -----------------------------------------------------------
if [ ! -f "$KEYSTORE" ]; then
  echo "   création de la clé de signature (une seule fois)"
  "$KEYTOOL" -genkeypair -keystore "$KEYSTORE" -storetype PKCS12 \
    -storepass "$KS_PASS" -keypass "$KS_PASS" -alias "$KS_ALIAS" \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=NG SCAN, OU=Mobile, O=NG SCAN, L=Douala, C=CM" -noprompt >/dev/null 2>&1
fi
if [ "$VARIANT" = "release" ]; then FINAL="$OUT/ngscan-1.0.0.apk"; else FINAL="$OUT/ngscan-1.0.0-debug.apk"; fi
"$JAVA" -jar "$APKSIGNER_JAR" sign \
  --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --ks-key-alias "$KS_ALIAS" --min-sdk-version 24 \
  --out "$FINAL" app.full.apk
"$JAVA" -jar "$APKSIGNER_JAR" verify --verbose "$FINAL" | head -6

echo
echo "== APK prêt : $FINAL ($(du -h "$FINAL" | cut -f1)) =="
echo "Installation : adb install -r \"$FINAL\""
echo "Ou copiez le fichier sur le téléphone et ouvrez-le (autoriser « sources inconnues »)."
