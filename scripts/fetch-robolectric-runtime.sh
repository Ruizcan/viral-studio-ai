#!/usr/bin/env bash
# Descarga con curl el runtime de Android 15 que usa Robolectric, para entornos donde las
# descargas de Gradle reciben 429 del proxy. Uso:
#   bash scripts/fetch-robolectric-runtime.sh ~/.robolectric-jars
#   ./gradlew testDebugUnitTest -ProbolectricJarsDir=$HOME/.robolectric-jars
set -euo pipefail
DIR="${1:-$HOME/.robolectric-jars}"
ART="android-all-instrumented-15-robolectric-13954326-i7.jar"
PATH_IN_REPO="org/robolectric/android-all-instrumented/15-robolectric-13954326-i7/$ART"
# Maven Central limita la descarga de este archivo (~200 MB) por IP: se prueba primero el
# espejo oficial de Google de Maven Central.
MIRRORS="https://maven-central.storage-download.googleapis.com/maven2 https://repo.maven.apache.org/maven2"
mkdir -p "$DIR"
if [ ! -s "$DIR/$ART" ] || [ "$(stat -c %s "$DIR/$ART")" -lt 1000000 ]; then
  for m in $MIRRORS; do
    if curl -sSfL --max-time 900 -o "$DIR/$ART.part" "$m/$PATH_IN_REPO" && [ "$(stat -c %s "$DIR/$ART.part")" -gt 1000000 ]; then
      mv "$DIR/$ART.part" "$DIR/$ART"; break
    fi
    rm -f "$DIR/$ART.part"
  done
fi
[ -s "$DIR/$ART" ] || { echo "No se pudo descargar $ART"; exit 1; }
echo "$DIR/$ART"
