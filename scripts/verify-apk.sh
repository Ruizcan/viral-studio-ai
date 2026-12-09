#!/usr/bin/env bash
# Verifica que una APK sea instalable y compatible con Android 15:
#  - firma válida (apksigner), alineación zip 4 KiB y 16 KiB (zipalign)
#  - minSdk / targetSdk, permisos y tipos de servicio en primer plano (aapt2)
#  - sin librerías nativas (o alineadas a 16 KiB); INTERNET sólo para Gemini TTS (opcional)
#  - (release) clases de kotlinx.serialization conservadas tras R8
# Uso: bash scripts/verify-apk.sh <apk> [release]
set -euo pipefail
APK="$1"; KIND="${2:-debug}"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}"
BT="$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)"
fail() { echo "FALLO: $*"; exit 1; }

echo "== $APK ($KIND) — build-tools $(basename "$BT")"
"$BT/apksigner" verify --verbose "$APK" | grep -E "Verified using v[234] scheme.*true" || fail "firma"
echo "Firma: OK"
"$BT/zipalign" -c -P 16 4 "$APK" && echo "Alineación zip (16 KiB para .so sin comprimir): OK" || fail "zipalign"

BADGING="$("$BT/aapt2" dump badging "$APK")"
echo "$BADGING" | grep -E "^package:|minSdkVersion|targetSdkVersion|uses-permission|launchable-activity" 
echo "$BADGING" | grep -q "targetSdkVersion:'35'" || fail "targetSdk debe ser 35 (Android 15)"
echo "$BADGING" | grep -q "minSdkVersion:'29'" || fail "minSdk esperado 29"
echo "$BADGING" | grep -q "android.permission.INTERNET" && echo "OK: INTERNET presente (sólo para la voz Gemini TTS opcional)"
echo "$BADGING" | grep -q "usesCleartextTraffic='true'" && fail "no se permite tráfico HTTP sin cifrar"
for perm in ACCESS_NETWORK_STATE RECEIVE_BOOT_COMPLETED; do
  echo "$BADGING" | grep -q "android.permission.$perm" && fail "permiso $perm no esperado (lo añade una dependencia)"
done
echo "$BADGING" | grep -q "FOREGROUND_SERVICE_MEDIA_PROCESSING" || fail "falta FOREGROUND_SERVICE_MEDIA_PROCESSING"
echo "$BADGING" | grep -q "launchable-activity" || fail "sin actividad lanzable"

MANIFEST="$("$BT/aapt2" dump xmltree --file AndroidManifest.xml "$APK")"
echo "$MANIFEST" | grep -A4 "E: service" | grep -q "foregroundServiceType(0x01010599)=0x00002001" \
  || fail "el servicio debe declarar foregroundServiceType=mediaProcessing|dataSync"
echo "Servicio en primer plano: mediaProcessing|dataSync OK"

SO="$(unzip -l "$APK" | awk '{print $4}' | grep '\.so$' || true)"
if [ -n "$SO" ]; then
  # Android 15 admite dispositivos con páginas de 16 KiB: los segmentos LOAD deben alinearse a 2**14.
  TMPSO="$(mktemp -d)"; unzip -q -o "$APK" 'lib/*' -d "$TMPSO"
  for so in $(find "$TMPSO/lib" -name '*.so' -path '*64*'); do
    al="$(readelf -lW "$so" | awk '/LOAD/{print $NF}' | sort -u)"
    for a in $al; do [ $((a)) -ge 16384 ] || fail "$(basename "$so") alineado a $a (< 16 KiB)"; done
    echo "Librería nativa $(echo "$so" | sed "s|$TMPSO/||"): LOAD alineado a 16 KiB OK"
  done
  rm -rf "$TMPSO"
else echo "Librerías nativas: ninguna (compatible con páginas de 16 KiB)"; fi

if [ "$KIND" = "release" ]; then
  TMP="$(mktemp -d)"; unzip -q -o "$APK" 'classes*.dex' -d "$TMP"
  for d in "$TMP"/classes*.dex; do "$BT/dexdump" "$d" 2>/dev/null | grep "Class descriptor" >> "$TMP/classes.txt" || true; done
  for cls in 'Lcom/viralstudio/ai/skills/SkillParams$$serializer;' 'Lcom/viralstudio/ai/engine/scene/Scene3D$$serializer;' \
             'Lcom/viralstudio/ai/export/ExportService;' 'Lcom/viralstudio/ai/MainActivity;'; do
    grep -qF "'$cls'" "$TMP/classes.txt" && echo "R8 conserva $cls" || fail "R8 eliminó $cls"
  done
  rm -rf "$TMP"
fi
echo "== APK verificada"
