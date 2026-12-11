#!/usr/bin/env python3
"""Valida los proyectos JSON v2 (demos de la app y ejemplos de la Skill) contra el JSON Schema.

Uso: python3 scripts/validate-projects.py [archivos...]   (requiere: pip install jsonschema)
La app aplica además ProjectValidator (referencias a componentes, nodos y rangos).
"""
import glob
import json
import sys

import jsonschema

root = __file__.rsplit('/scripts/', 1)[0] if '/scripts/' in __file__ else '.'
schema = json.load(open(f'{root}/skills/viral-studio-3d/schema/video-project.schema.json', encoding='utf-8'))
jsonschema.Draft202012Validator.check_schema(schema)
validator = jsonschema.Draft202012Validator(schema)
files = sys.argv[1:] or sorted(glob.glob(f'{root}/app/src/main/assets/projects/*.json') + glob.glob(f'{root}/skills/viral-studio-3d/examples/projects/*.json'))
fail = 0
for f in files:
    errors = list(validator.iter_errors(json.load(open(f, encoding='utf-8'))))
    for e in errors[:10]:
        print(f'ERROR {f}: {"/".join(map(str, e.path))}: {e.message[:160]}')
    print(('OK   ' if not errors else 'FAIL ') + f)
    fail |= bool(errors)
sys.exit(1 if fail or not files else 0)
