#!/usr/bin/env python3
"""Comparación visual de versiones con fotogramas equivalentes.

Uso:
  python3 tools/render-preview/compare.py salida.png v1.mp4:V1 v2.mp4:V2 [--t 1,4,8,12,16]
  python3 tools/render-preview/compare.py salida.png v1.mp4:V1 v2.mp4:V2 --rel 0.05,0.3,0.6,0.9

--t   instantes absolutos (s), los mismos en todas las versiones (misma narración).
--rel fracciones de la duración de cada video (cuando las duraciones difieren).
Cada fila es un instante; cada columna, una versión. Además, por versión: duración,
resolución y silencio final medido con silencedetect (-40 dB).
"""
import argparse
import os
import re
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw, ImageFont


def probe(path):
    out = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration:stream=width,height",
                          "-of", "default=nw=1", path], capture_output=True, text=True).stdout
    vals = dict(re.findall(r"(\w+)=([\d.]+)", out))
    return float(vals.get("duration", 0)), int(vals.get("width", 0)), int(vals.get("height", 0))


def tail_silence(path, duration):
    err = subprocess.run(["ffmpeg", "-i", path, "-af", "silencedetect=n=-40dB:d=0.3", "-f", "null", "-"],
                         capture_output=True, text=True).stderr
    starts = [float(x) for x in re.findall(r"silence_start: ([\d.]+)", err)]
    ends = [float(x) for x in re.findall(r"silence_end: ([\d.]+)", err)]
    if starts and (len(ends) < len(starts) or ends[-1] >= duration - 0.05):
        return duration - starts[-1]
    return 0.0


def frame(path, t, w, h, tmp):
    out = os.path.join(tmp, f"f{abs(hash((path, t)))}.png")
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-ss", f"{t:.3f}", "-i", path, "-frames:v", "1",
                    "-vf", f"scale={w}:{h}", out], check=True)
    return Image.open(out).convert("RGB")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("out")
    ap.add_argument("videos", nargs="+", help="ruta.mp4:Etiqueta")
    ap.add_argument("--t", default=None)
    ap.add_argument("--rel", default=None)
    ap.add_argument("--width", type=int, default=270)
    a = ap.parse_args()
    vids = [(v.rsplit(":", 1) + [os.path.basename(v)])[:2] if ":" in v else [v, os.path.basename(v)] for v in a.videos]
    info = [probe(p) for p, _ in vids]
    w = a.width; h = int(w * 16 / 9)
    font_path = "/usr/share/fonts/opentype/inter/Inter-SemiBold.otf"
    font = ImageFont.truetype(font_path, 15) if os.path.exists(font_path) else ImageFont.load_default()
    small = ImageFont.truetype(font_path, 12) if os.path.exists(font_path) else ImageFont.load_default()
    if a.rel:
        rows = [("rel", float(x)) for x in a.rel.split(",")]
    else:
        ts = [float(x) for x in (a.t or "1,4,7,10,13,16").split(",")]
        rows = [("abs", t) for t in ts]
    head = 64; lab = 70
    sheet = Image.new("RGB", (lab + w * len(vids), head + h * len(rows)), (12, 12, 12))
    d = ImageDraw.Draw(sheet)
    with tempfile.TemporaryDirectory() as tmp:
        for ci, ((path, name), (dur, vw, vh)) in enumerate(zip(vids, info)):
            x = lab + ci * w
            sil = tail_silence(path, dur)
            d.text((x + 8, 6), name, fill=(255, 255, 255), font=font)
            d.text((x + 8, 26), f"{dur:.2f} s · {vw}×{vh}", fill=(190, 190, 190), font=small)
            d.text((x + 8, 42), f"silencio final {sil:.2f} s", fill=(255, 120, 100) if sil > 1.0 else (140, 220, 150), font=small)
            for ri, (kind, v) in enumerate(rows):
                t = v * dur if kind == "rel" else v
                if t >= dur:
                    continue
                sheet.paste(frame(path, t, w, h, tmp), (x, head + ri * h))
        for ri, (kind, v) in enumerate(rows):
            label = f"{v * 100:.0f} %" if kind == "rel" else f"{v:.1f} s"
            d.text((8, head + ri * h + h // 2 - 8), label, fill=(255, 255, 255), font=font)
    sheet.save(a.out)
    print(a.out, sheet.size)


if __name__ == "__main__":
    sys.exit(main())
