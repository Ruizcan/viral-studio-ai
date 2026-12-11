#!/usr/bin/env python3
"""Convierte las fuentes de texto de la biblioteca narrativa en los JSON de la app.

  hechos.txt        → app/src/main/assets/knowledge/hechos.json
  referencias/*.txt → app/src/main/assets/narrative-skills/referencias/<skill>.json

Formato de una referencia:
  @id | skill | estructura | gancho | título | etiqueta1,etiqueta2
  línea narrada [x]          x = f ficción · h:ID hecho verificado · p hipótesis · r humor · o opinión · n sin afirmación
  = por qué funciona (una línea)
Uso: python3 tools/narrative-library/build.py   (desde la raíz del repositorio)
"""
import json, os, re, sys, glob

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(ROOT, "app/src/main/assets")
KINDS = {"f": "ficcion", "h": "hecho", "p": "hipotesis", "r": "humor", "o": "opinion", "n": "ninguna"}

def facts():
    out = []
    for ln in open(os.path.join(HERE, "hechos.txt"), encoding="utf-8"):
        if not ln.strip(): continue
        fid, tema, claves, texto, fuente = [x.strip() for x in ln.split("|")]
        out.append({"id": fid, "tema": tema, "claves": [c.strip() for c in claves.split(",")], "texto": texto, "fuente": fuente})
    return out

def medical_ids():
    d = json.load(open(os.path.join(ASSETS, "knowledge/medico.json"), encoding="utf-8"))
    return {f"{t['id']}-{i+1}" for t in d["temas"] for i in range(len(t["hechos"]))}

def refs(path, known):
    out, cur, errs = [], None, []
    for n, ln in enumerate(open(path, encoding="utf-8"), 1):
        ln = ln.rstrip("\n")
        if not ln.strip() or ln.startswith("#"): continue
        if ln.startswith("@"):
            parts = [x.strip() for x in ln[1:].split("|")]
            if len(parts) != 6: errs.append(f"{path}:{n}: cabecera con {len(parts)} campos"); continue
            cur = {"id": parts[0], "skill": parts[1], "structure": parts[2], "hook": parts[3], "title": parts[4],
                   "tags": [t.strip() for t in parts[5].split(",") if t.strip()], "lines": [], "why": ""}
            out.append(cur); continue
        if ln.startswith("="):
            cur["why"] = ln[1:].strip(); continue
        m = re.match(r"^(.*\S)\s*\[([a-z])(?::([\w.-]+))?\]\s*$", ln)
        if not m: errs.append(f"{path}:{n}: línea sin etiqueta: {ln}"); continue
        t, k, f = m.group(1), m.group(2), m.group(3)
        if k not in KINDS: errs.append(f"{path}:{n}: etiqueta desconocida {k}"); continue
        if k == "h" and f not in known: errs.append(f"{path}:{n}: hecho sin respaldo «{f}»"); continue
        line = {"t": t, "c": KINDS[k]}
        if f: line["f"] = f
        cur["lines"].append(line)
    return out, errs

def main():
    fs = facts()
    json.dump({"version": 1, "nota": "Hechos verificados con su fuente. Sólo conocimiento bien establecido; se usan para respaldar afirmaciones de los guiones.", "hechos": fs},
              open(os.path.join(ASSETS, "knowledge/hechos.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    known = {f["id"] for f in fs} | medical_ids()
    os.makedirs(os.path.join(ASSETS, "narrative-skills/referencias"), exist_ok=True)
    errs, total = [], 0
    for p in sorted(glob.glob(os.path.join(HERE, "referencias/*.txt"))):
        r, e = refs(p, known); errs += e; total += len(r)
        name = os.path.splitext(os.path.basename(p))[0]
        json.dump(r, open(os.path.join(ASSETS, f"narrative-skills/referencias/{name}.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    for e in errs: print("ERROR", e)
    print(f"{len(fs)} hechos · {total} referencias")
    sys.exit(1 if errs else 0)

main()
