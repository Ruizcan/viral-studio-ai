#!/usr/bin/env bash
# Prepara un entorno Linux (Claude Code Cloud, CI o local) para compilar Viral Studio AI.
# Requisitos de red: dl.google.com (SDK), maven.google.com / repo.maven.apache.org,
# services.gradle.org. Es idempotente.
set -euo pipefail

ANDROID_HOME="${ANDROID_HOME:-/opt/android-sdk}"
CMDLINE_TOOLS_ZIP="commandlinetools-linux-13114758_latest.zip"
REPO_DIR="$(cd "$(dirname "$0")/.." && pwd)"

echo "==> JDK"
if ! command -v java >/dev/null; then
  apt-get update -qq && apt-get install -y -qq openjdk-17-jdk-headless
fi
java -version 2>&1 | head -1

echo "==> Android SDK en $ANDROID_HOME"
if [ ! -x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" ]; then
  mkdir -p "$ANDROID_HOME/cmdline-tools"
  tmp="$(mktemp -d)"
  curl -sSfL -o "$tmp/clt.zip" "https://dl.google.com/android/repository/$CMDLINE_TOOLS_ZIP"
  unzip -q "$tmp/clt.zip" -d "$tmp"
  rm -rf "$ANDROID_HOME/cmdline-tools/latest"
  mv "$tmp/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
  rm -rf "$tmp"
fi
yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --licenses >/dev/null || true
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "platform-tools" "platforms;android-36" "build-tools;36.0.0" >/dev/null

echo "sdk.dir=$ANDROID_HOME" > "$REPO_DIR/local.properties"

echo "==> Herramientas de verificación (opcionales)"
if ! command -v glslangValidator >/dev/null || ! command -v ffmpeg >/dev/null; then
  (apt-get install -y -qq glslang-tools ffmpeg || (apt-get update -qq && apt-get install -y -qq glslang-tools ffmpeg)) || \
    echo "Aviso: no se pudieron instalar glslang-tools/ffmpeg"
fi

echo "==> Listo. Compila con: ./gradlew assembleDebug testDebugUnitTest"
