#!/usr/bin/env bash
# Validation du moteur sur scènes synthétiques (mêmes classes Java que l'APK).
# Produit : tools/validation/output/*.png + rapport.md (résultats reproductibles).
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/../.." && pwd)"
JAVA_HOME="${JAVA_HOME:?définir JAVA_HOME (JDK 17)}"
JAVA="$JAVA_HOME/bin/java"
ECJ="${ECJ_JAR:-$ROOT/tools/android-toolchain/ecj.jar}"
OUT="$HERE/output"
BUILD="$(mktemp -d)"
mkdir -p "$OUT" "$BUILD"

echo "== compilation du moteur (Java pur, sans Android) =="
"$JAVA" -jar "$ECJ" -source 1.8 -target 1.8 -nowarn -d "$BUILD" \
  "$ROOT"/android/app/src/main/java/cm/ngscan/core/{Rgb,Gray,ImgProc,BlobAnalyzer,Result,Quality,Params,Counter,Calibration,Tracker,DoubleCount}.java
"$JAVA" -jar "$ECJ" -source 1.8 -target 1.8 -nowarn -cp "$BUILD" -d "$BUILD" "$HERE/CalibValidate.java"

echo "== scènes synthétiques + comptage =="
"$JAVA" -Djava.awt.headless=true -cp "$BUILD" CalibValidate "$OUT"
echo
echo "Rapport : $OUT/rapport.md — images : $OUT/*.png"
