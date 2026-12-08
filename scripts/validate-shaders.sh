#!/usr/bin/env bash
# Valida todos los shaders GLSL ES 3.00 de la app con glslangValidator (Khronos).
set -euo pipefail
cd "$(dirname "$0")/../app/src/main/assets/shaders"
command -v glslangValidator >/dev/null || { echo "Falta glslangValidator (apt-get install glslang-tools)"; exit 1; }
fail=0
for f in *.vert *.frag; do
  if glslangValidator "$f" >/dev/null; then echo "OK   $f"; else echo "FAIL $f"; glslangValidator "$f" || true; fail=1; fi
done
exit $fail
