#!/usr/bin/env bash
# Genera chatterbox-latam-v1.zip desde los pesos OFICIALES, con versiones fijadas (procedencia verificable).
# Uso: bash tools/chatterbox-export/build-package.sh <carpeta-de-trabajo>
# Necesita ≈ 12 GB de disco, ≈ 12 GB de RAM y acceso a huggingface.co, github.com y storage.googleapis.com.
set -euo pipefail
W=$(realpath -m "${1:?carpeta de trabajo}"); HERE=$(cd "$(dirname "$0")" && pwd)
SPACE=ResembleAI/Chatterbox-Multilingual-TTS-es-mx-latam; SPACE_SHA=0d2648c4c1637eccfa8d45c7e192a0ad8d5b1fca
LATAM=ResembleAI/Chatterbox-Multilingual-es-mx-latam;    LATAM_SHA=27e595bf2fe7be0533ca299d9afafcde08b7cca7
BASE=ResembleAI/chatterbox;                              BASE_SHA=5bb1f6ee58e50c3b8d408bc82a6d3740c2db6e18
OCS_REPO=https://github.com/VladOS95-cyber/onnx_conversion_scripts.git; OCS_SHA=b8b5f7f75436de240639e777dce2b7e26a305681
mkdir -p "$W"/{ckpt,space,ref,export,pkg}
get() { curl -fsSL --retry 4 --retry-delay 5 -o "$2" "$1"; }
echo "== Pesos oficiales (revisiones fijadas)"
for f in t3_es_mx_latam.safetensors s3gen_v3.pt grapheme_mtl_merged_expanded_v1.json; do
  [ -s "$W/ckpt/$f" ] || get "https://huggingface.co/$LATAM/resolve/$LATAM_SHA/$f" "$W/ckpt/$f"; done
for f in ve.pt conds.pt; do [ -s "$W/ckpt/$f" ] || get "https://huggingface.co/$BASE/resolve/$BASE_SHA/$f" "$W/ckpt/$f"; done
echo "== Código de la demo oficial LATAM (Space $SPACE_SHA)"
curl -fsSL "https://huggingface.co/api/spaces/$SPACE/tree/$SPACE_SHA?recursive=true" \
  | python3 -c 'import sys,json; [print(e["path"]) for e in json.load(sys.stdin) if e["type"]=="file" and e["path"].startswith("chatterbox/src/") and e["path"].endswith(".py")]' \
  > "$W/space-files.txt"
while read -r p; do mkdir -p "$W/space/$(dirname "$p")"; [ -s "$W/space/$p" ] || get "https://huggingface.co/spaces/$SPACE/resolve/$SPACE_SHA/$p" "$W/space/$p"; done < "$W/space-files.txt"
echo "== Scripts de conversión ONNX base ($OCS_SHA)"
[ -d "$W/ocs" ] || git clone -q "$OCS_REPO" "$W/ocs"; git -C "$W/ocs" checkout -q "$OCS_SHA"
echo "== Voces de referencia de la demo oficial"
[ -s "$W/ref/es_mx_f1.wav" ] || get https://storage.googleapis.com/chatterbox-demo-samples/mtl-v3-single-language-prompts/es-latam/es_mx_f1.wav "$W/ref/es_mx_f1.wav"
[ -s "$W/ref/es_m1.flac" ] || get https://storage.googleapis.com/chatterbox-demo-samples/mtl_prompts/es_m1.flac "$W/ref/es_m1.flac"
export CB_SPACE_SRC="$W/space/chatterbox/src" CB_CKPT="$W/ckpt" CB_OUT="$W/export" CB_REF="$W/ref" CB_OCS="$W/ocs/chatterbox"
cd "$W"   # los scripts se pasan por ruta; nada se ejecuta desde las carpetas descargadas
echo "== Exportar T3 (LM con caché KV)";            python "$HERE/export_lm.py"
echo "== Exportar s3gen (codificador, estimador, vocoder)"; python "$HERE/export_dec3.py"
echo "== Voces, tablas y cuantización int8";        python "$HERE/voices.py"
rm -f "$W/export/t3_lm.onnx" "$W/export/s3gen_encoder.onnx" "$W/export/s3gen_estimator.onnx"
echo "== Empaquetar";                                python "$HERE/package.py" "$W/export" "$W/ckpt" "$W/pkg"
sha256sum "$W/pkg/chatterbox-latam-v1.zip" | tee "$W/pkg/chatterbox-latam-v1.zip.sha256"
