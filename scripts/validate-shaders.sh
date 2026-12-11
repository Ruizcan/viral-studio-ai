#!/usr/bin/env bash
# Valida todos los shaders GLSL ES 3.00 de la app con glslangValidator (Khronos).
# Los shaders v2 usan '#include' y variantes (#define): se preprocesan igual que en la app
# (ShaderSource.kt) antes de validarlos, incluidas las variantes SKINNED e INSTANCED.
set -euo pipefail
cd "$(dirname "$0")/../app/src/main/assets/shaders"
command -v glslangValidator >/dev/null || { echo "Falta glslangValidator (apt-get install glslang-tools)"; exit 1; }
fail=0
check() { # archivo-a-validar etiqueta
  if glslangValidator "$1" >/dev/null; then echo "OK   $2"; else echo "FAIL $2"; glslangValidator "$1" || true; fail=1; fi
}
for f in *.vert *.frag; do check "$f" "$f"; done

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
pre() { # archivo defines... -> stdout (mismo algoritmo que ShaderSource.preprocess)
  python3 - "$@" <<'PY'
import sys, re, os
path, defines = sys.argv[1], sys.argv[2:]
base = os.path.dirname(path)
lines = open(path).read().split('\n')
out = []
for i, l in enumerate(lines):
    m = re.match(r'\s*#include\s+"([^"]+)"', l)
    if m:
        out.append(open(os.path.join(base, m.group(1))).read())
    else:
        out.append(l)
    if i == 0:
        out.extend('#define ' + d for d in defines)
print('\n'.join(out))
PY
}
for f in v2/*.vert v2/*.frag; do
  name=$(basename "$f"); ext="${name##*.}"
  pre "$f" > "$tmp/$name"; check "$tmp/$name" "$f"
  if [ "$name" = "std.vert" ]; then
    for d in SKINNED INSTANCED; do pre "$f" "$d" > "$tmp/std_$d.vert"; check "$tmp/std_$d.vert" "$f [$d]"; done
  fi
done
exit $fail
