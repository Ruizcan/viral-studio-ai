"""Empaqueta la conversión ONNX de Chatterbox LATAM para la app (formato 1).

Entrada: la carpeta de export_lm.py / export_dec3.py / voices.py + cuantización int8.
Salida: <out>/chatterbox-latam-v1/ y <out>/chatterbox-latam-v1.zip (sin compresión).
Uso: python -I package.py <export_dir> <ckpt_dir> <out_dir>
"""
import sys, os, json, hashlib, struct, zipfile, shutil, numpy as np
src, ckpt, out = sys.argv[1:4]
name = 'chatterbox-latam-v1'; d = os.path.join(out, name); os.makedirs(os.path.join(d, 'voices'), exist_ok=True)
for f in ['t3_lm_int8.onnx', 's3gen_encoder_int8.onnx', 's3gen_estimator_int8.onnx', 'hift.onnx']:
    shutil.copy(os.path.join(src, f), os.path.join(d, f))
shutil.copy(os.path.join(ckpt, 'grapheme_mtl_merged_expanded_v1.json'), os.path.join(d, 'tokenizer.json'))
T = np.load(os.path.join(src, 'tables.npz'))
order = ['text_emb', 'text_pos', 'speech_emb', 'speech_pos', 'emotion']
with open(os.path.join(d, 'tables.f16'), 'wb') as f:
    for k in order: f.write(T[k].astype('<f2').tobytes())
tables = {k: list(T[k].shape) for k in order}
VOICES = [
    ('es_mx_f1', 'Mujer · México (demo oficial LATAM)', 'Voz de referencia de la demo oficial es-MX/LATAM de Resemble AI.'),
    ('es_m1', 'Hombre · español (demo oficial)', 'Voz de referencia de los ejemplos multilingües de Resemble AI; el acento final lo da el modelo LATAM.'),
]
for vid, _, _ in VOICES:
    V = np.load(os.path.join(src, f'voice_{vid}.npz'))
    with open(os.path.join(d, 'voices', vid + '.cbv'), 'wb') as f:
        f.write(b'CBV1')
        c = V['cond']; f.write(struct.pack('<ii', *c.shape)); f.write(c.astype('<f4').tobytes())
        p = V['prompt_token']; f.write(struct.pack('<i', len(p))); f.write(p.astype('<i4').tobytes())
        q = V['prompt_feat']; f.write(struct.pack('<ii', *q.shape)); f.write(q.astype('<f4').tobytes())
        e = V['embedding']; f.write(struct.pack('<i', len(e))); f.write(e.astype('<f4').tobytes())
with open(os.path.join(d, 'LICENCIA.txt'), 'w') as f:
    f.write('''Chatterbox Multilingual es-MX/LATAM — Resemble AI — licencia MIT.
Modelo original: https://huggingface.co/ResembleAI/Chatterbox-Multilingual-es-mx-latam
Código y componentes base: https://huggingface.co/ResembleAI/chatterbox (MIT).

MIT License — Copyright (c) 2025 Resemble AI
Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
documentation files (the "Software"), to deal in the Software without restriction, including without limitation
the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
permit persons to whom the Software is furnished to do so, subject to the following conditions:
The above copyright notice and this permission notice shall be included in all copies or substantial portions of
the Software.
THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE
WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR
COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR
OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.

Conversión (Viral Studio AI, tools/chatterbox-export): pesos t3_es_mx_latam.safetensors y s3gen_v3.pt
exportados a ONNX (opset 17) y cuantizados a int8 dinámico (MatMul/Gemm, por canal, reduce_range) con onnxruntime.
Las voces .cbv son condicionamientos precalculados a partir de los audios de referencia de la demo oficial.
El audio generado por esta conversión NO lleva la marca de agua Perth del paquete original.
''')
files = {}
for root, _, fs in os.walk(d):
    for fn in sorted(fs):
        p = os.path.join(root, fn); rel = os.path.relpath(p, d)
        h = hashlib.sha256()
        with open(p, 'rb') as f:
            for b in iter(lambda: f.read(1 << 20), b''): h.update(b)
        files[rel] = {'sha256': h.hexdigest(), 'bytes': os.path.getsize(p)}
manifest = {
    'format': 1, 'id': name, 'model': 'ResembleAI/Chatterbox-Multilingual-es-mx-latam',
    'language': 'es', 'sampleRate': 24000, 'tokenRate': 25,
    'quantization': 'LM, codificador y estimador int8 dinámico (por canal, reduce_range); vocoder float32; tablas float16',
    'tables': tables, 'voices': [{'id': v, 'label': l, 'description': ds} for v, l, ds in VOICES],
    'files': files,
}
with open(os.path.join(d, 'manifest.json'), 'w') as f: json.dump(manifest, f, ensure_ascii=False, indent=1)
z = os.path.join(out, name + '.zip')
with zipfile.ZipFile(z, 'w', zipfile.ZIP_STORED, allowZip64=True) as zf:
    for root, _, fs in os.walk(d):
        for fn in sorted(fs):
            p = os.path.join(root, fn); zf.write(p, os.path.relpath(p, d))
print(z, os.path.getsize(z), json.dumps(files, indent=0)[:600])
