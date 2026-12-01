#!/usr/bin/env bash
# ---------------------------------------------------------------------------
# Récupère la chaîne d'outils Android minimale (sans Android Studio) :
#   aapt2, android.jar (API 34), d8.jar, apksigner.jar, ecj.jar
# Sources publiques, toutes téléchargeables via GitHub / npm / PyPI.
#
# Usage : ./tools/fetch-toolchain.sh [dossier]
# ---------------------------------------------------------------------------
set -euo pipefail

DEST="${1:-$(cd "$(dirname "$0")" && pwd)/android-toolchain}"
mkdir -p "$DEST"

need() { [ -s "$2" ] && echo "  ✓ $1 déjà présent" || return 1; }

echo "== aapt2 =="
if ! need aapt2 "$DEST/aapt2"; then
  npm pack aaptjs3 --silent >/dev/null 2>&1 || npm pack aaptjs3 >/dev/null
  tar -xzf aaptjs3-*.tgz package/bin/x64/linux/aapt2
  mv package/bin/x64/linux/aapt2 "$DEST/aapt2"
  chmod +x "$DEST/aapt2"
  rm -rf package aaptjs3-*.tgz
  echo "  ✓ aapt2"
fi

echo "== android.jar + d8 + apksigner + ecj =="
if ! need android.jar "$DEST/android.jar"; then
  echo "  → téléchargez depuis votre SDK local :"
  echo "     \$ANDROID_HOME/platforms/android-34/android.jar"
  echo "     \$ANDROID_HOME/build-tools/34.0.0/lib/d8.jar"
  echo "     \$ANDROID_HOME/build-tools/34.0.0/lib/apksigner.jar"
  echo "     (ou via sdkmanager \"platforms;android-34\" \"build-tools;34.0.0\")"
  echo "  Ces fichiers ne sont pas redistribués ici pour respecter les licences Google."
fi

echo "== JDK 17 (si absent) =="
if ! command -v java >/dev/null 2>&1; then
  echo "  pip install jdk4py==17.0.9.2 --target $DEST/jdk"
  echo "  export JAVA_HOME=$DEST/jdk/jdk4py/java-runtime"
fi
echo "Terminé."
