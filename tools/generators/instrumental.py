import json, math, sys
def mat(c, **k): d = {"color": c}; d.update(k); return d
steel = mat("#c9cfd6", metallic=0.95, roughness=0.22, texture="metal", textureScale=2)
steel_dark = mat("#9aa3ad", metallic=0.9, roughness=0.3, texture="metal", textureScale=2)
items = []
def arc(r, a0, a1, n=10, y0=0.0):
    return [[round(r*math.cos(math.radians(a0+(a1-a0)*i/n)), 4), round(y0 + r*math.sin(math.radians(a0+(a1-a0)*i/n)), 4), 0] for i in range(n+1)]

items.append({"id": "instrumental.pinzas", "name": "Pinzas de disección", "tags": ["pinzas", "instrumental", "quirúrgico", "acero"],
  "description": "Pinzas de acero de dos ramas (uso ilustrativo, educativo).", "params": {}, "previewDistance": 3,
  "nodes": [{"id": "rama_a", "position": [0, 0, 0.03], "rotation": [0, 0, 2.2], "children": [
              {"position": [0, -0.7, 0], "geometry": {"type": "roundedBox", "width": 0.11, "height": 1.5, "depth": 0.03, "cornerRadius": 0.012}, "material": steel},
              {"position": [0, -1.55, 0], "geometry": {"type": "cone", "radius": 0.055, "height": 0.25, "segments": 12}, "rotation": [0, 0, 180], "scale": [1, 1, 0.3], "material": steel}]},
            {"id": "rama_b", "position": [0, 0, -0.03], "rotation": [0, 0, -2.2], "children": [
              {"position": [0, -0.7, 0], "geometry": {"type": "roundedBox", "width": 0.11, "height": 1.5, "depth": 0.03, "cornerRadius": 0.012}, "material": steel},
              {"position": [0, -1.55, 0], "geometry": {"type": "cone", "radius": 0.055, "height": 0.25, "segments": 12}, "rotation": [0, 0, 180], "scale": [1, 1, 0.3], "material": steel}]},
            {"id": "union", "position": [0, 0.05, 0], "geometry": {"type": "roundedBox", "width": 0.12, "height": 0.14, "depth": 0.1, "cornerRadius": 0.03}, "material": steel},
            {"id": "estriado", "position": [0, -0.55, 0.05], "geometry": {"type": "box", "width": 0.08, "height": 0.4, "depth": 0.004}, "material": mat("#9aa3ad", metallic=0.9, roughness=0.5, texture="stripes", textureScale=12)}]})
def blade(id, rotz, z):
    return {"id": id, "position": [0, 0, z], "rotation": [0, 0, rotz], "children": [
        {"position": [0, 0.55, 0], "geometry": {"type": "cone", "radius": 0.07, "height": 1.1, "segments": 16}, "scale": [1, 1, 0.22], "material": steel},
        {"position": [0, -0.45, 0], "geometry": {"type": "roundedBox", "width": 0.07, "height": 0.9, "depth": 0.04, "cornerRadius": 0.015}, "material": steel},
        {"position": [0, -1.05, 0], "rotation": [90, 0, 0], "geometry": {"type": "torus", "radius": 0.17, "tube": 0.035, "segments": 28, "rings": 10}, "material": steel}]}
items.append({"id": "instrumental.tijeras", "name": "Tijeras quirúrgicas", "tags": ["tijeras", "instrumental", "quirúrgico", "acero"],
  "description": "Tijeras de acero con anillas (uso ilustrativo, educativo). Parámetro: apertura (grados).", "params": {"apertura": 12}, "previewDistance": 3.4,
  "nodes": [{"id": "hoja_a", "rotation": [0, 0, "$apertura"], "children": [blade("a", 0, 0.025)]},
            {"id": "hoja_b", "rotation": [0, 0, 0], "children": [blade("b", 0, -0.025)]},
            {"id": "tornillo", "rotation": [90, 0, 0], "geometry": {"type": "cylinder", "radius": 0.05, "height": 0.1, "segments": 16}, "material": steel_dark}]})
items.append({"id": "instrumental.bisturi", "name": "Bisturí", "tags": ["bisturí", "escalpelo", "instrumental", "quirúrgico"],
  "description": "Mango de bisturí con hoja curva (uso ilustrativo, educativo).", "params": {}, "previewDistance": 2.8,
  "nodes": [{"id": "mango", "position": [0, -0.55, 0], "geometry": {"type": "roundedBox", "width": 0.16, "height": 1.3, "depth": 0.05, "cornerRadius": 0.02}, "material": steel},
            {"id": "estrias", "position": [0, -0.75, 0.027], "geometry": {"type": "box", "width": 0.1, "height": 0.5, "depth": 0.004}, "material": mat("#8d969f", metallic=0.9, roughness=0.55, texture="stripes", textureScale=14)},
            {"id": "hoja", "position": [0.0, 0.32, 0], "scale": [1, 1, 0.06], "geometry": {"type": "lathe", "segments": 24,
              "profile": [[0.0, 0.42], [0.06, 0.3], [0.1, 0.1], [0.1, -0.1], [0.07, -0.3], [0.0, -0.33]]}, "material": mat("#e3e8ee", metallic=1, roughness=0.12)}]})
items.append({"id": "instrumental.jeringa", "name": "Jeringa", "tags": ["jeringa", "inyección", "aguja", "vacuna", "medicamento"],
  "description": "Jeringa translúcida con émbolo y aguja. Parámetros: liquido (color), nivel (0..1).", "params": {"liquido": "#7fd3ff", "nivel": 0.6}, "previewDistance": 3.2,
  "nodes": [{"id": "cilindro", "geometry": {"type": "cylinder", "radius": 0.13, "height": 1.3, "segments": 32}, "material": mat("#ffffff", opacity=0.28, roughness=0.08, rim=0.5, doubleSided=True)},
            {"id": "liquido", "position": [0, 0.08, 0], "scale": [1, "$nivel", 1], "geometry": {"type": "cylinder", "radius": 0.115, "height": 1.1, "segments": 28}, "material": mat("$liquido", opacity=0.7, roughness=0.1)},
            {"id": "tapon", "position": [0, -0.52, 0], "geometry": {"type": "cylinder", "radius": 0.118, "height": 0.08, "segments": 28}, "material": mat("#2b2b30", roughness=0.7)},
            {"id": "embolo", "position": [0, -1.0, 0], "geometry": {"type": "box", "width": 0.05, "height": 0.9, "depth": 0.05}, "material": mat("#f2f2f2", roughness=0.5)},
            {"id": "apoyo", "position": [0, -1.47, 0], "geometry": {"type": "cylinder", "radius": 0.15, "height": 0.03, "segments": 24}, "material": mat("#f2f2f2", roughness=0.5)},
            {"id": "aletas", "position": [0, -0.63, 0], "geometry": {"type": "roundedBox", "width": 0.6, "height": 0.03, "depth": 0.2, "cornerRadius": 0.01}, "material": mat("#f7f7f7", opacity=0.8, roughness=0.3)},
            {"id": "cono", "position": [0, 0.72, 0], "geometry": {"type": "cone", "radius": 0.06, "height": 0.14, "segments": 18}, "material": mat("#f7f7f7", opacity=0.6, roughness=0.2)},
            {"id": "aguja", "position": [0, 1.15, 0], "geometry": {"type": "cylinder", "radius": 0.008, "height": 0.75, "segments": 10}, "material": mat("#e3e8ee", metallic=1, roughness=0.15)}]})
needle = arc(0.3, 200, 335, 14)
items.append({"id": "instrumental.aguja_sutura", "name": "Aguja de sutura con hilo", "tags": ["sutura", "puntos", "aguja", "hilo", "herida", "cicatrización"],
  "description": "Aguja curva (3/8 de círculo) con hilo de sutura (uso ilustrativo, educativo). Parámetro: hilo (color).", "params": {"hilo": "#5b3fa0"}, "previewDistance": 2,
  "nodes": [{"id": "aguja", "geometry": {"type": "tube", "radius": 0.014, "radiusTop": 0.003, "path": needle, "segments": 12}, "material": mat("#e3e8ee", metallic=1, roughness=0.15)},
            {"id": "hilo", "geometry": {"type": "tube", "radius": 0.007, "path": [needle[0], [-0.38, -0.02, 0.05], [-0.55, 0.12, 0.1], [-0.7, 0.05, 0.0], [-0.85, 0.2, -0.05]], "segments": 10}, "material": mat("$hilo", roughness=0.6)}]})
items.append({"id": "instrumental.microscopio", "name": "Microscopio óptico", "tags": ["microscopio", "laboratorio", "células", "ciencia", "aumento"],
  "description": "Microscopio de laboratorio con platina, objetivos y ocular.", "params": {"color": "#f2f2f2"}, "previewDistance": 4.2, "previewHeight": 0.9,
  "nodes": [{"id": "base", "position": [0, 0.06, 0], "geometry": {"type": "roundedBox", "width": 1.0, "height": 0.12, "depth": 0.7, "cornerRadius": 0.05}, "material": mat("$color", roughness=0.4)},
            {"id": "brazo", "geometry": {"type": "tube", "radius": 0.08, "path": [[0, 0.1, -0.25], [0, 0.8, -0.35], [0, 1.4, -0.25], [0, 1.65, -0.05]], "segments": 18}, "material": mat("$color", roughness=0.4)},
            {"id": "platina", "position": [0, 0.75, 0.05], "geometry": {"type": "roundedBox", "width": 0.6, "height": 0.05, "depth": 0.5, "cornerRadius": 0.02}, "material": mat("#2c2f36", roughness=0.5)},
            {"id": "portaobjetos", "position": [0, 0.78, 0.08], "geometry": {"type": "box", "width": 0.4, "height": 0.01, "depth": 0.14}, "material": mat("#dff4ff", opacity=0.6, roughness=0.05)},
            {"id": "revolver", "position": [0, 1.3, 0.05], "geometry": {"type": "cylinder", "radius": 0.16, "height": 0.08, "segments": 24}, "material": steel},
            {"id": "objetivo", "position": [0, 1.13, 0.05], "geometry": {"type": "cylinder", "radiusTop": 0.06, "radiusBottom": 0.035, "height": 0.25, "segments": 18}, "material": steel},
            {"id": "tubo", "position": [0, 1.55, 0.05], "rotation": [-25, 0, 0], "geometry": {"type": "cylinder", "radius": 0.07, "height": 0.5, "segments": 20}, "material": mat("$color", roughness=0.4)},
            {"id": "ocular", "position": [0, 1.85, 0.2], "rotation": [-25, 0, 0], "geometry": {"type": "cylinder", "radius": 0.05, "height": 0.2, "segments": 16}, "material": mat("#1e2026", roughness=0.4)},
            {"id": "enfoque", "position": [0.12, 0.85, -0.32], "rotation": [0, 0, 90], "geometry": {"type": "cylinder", "radius": 0.1, "height": 0.08, "segments": 20}, "material": mat("#1e2026", roughness=0.5)},
            {"id": "luz", "position": [0, 0.2, 0.05], "geometry": {"type": "cylinder", "radius": 0.08, "height": 0.08, "segments": 18}, "material": mat("#fff6d8", emissive="#fff3c4", emissiveIntensity=1.5)}]})
items.append({"id": "instrumental.espejo_dental", "name": "Espejo dental", "tags": ["dentista", "espejo", "dental", "odontología", "dientes"],
  "description": "Espejo odontológico (uso ilustrativo, educativo).", "params": {}, "previewDistance": 2.6,
  "nodes": [{"id": "mango", "position": [0, -0.5, 0], "geometry": {"type": "cylinder", "radius": 0.05, "height": 1.2, "segments": 16}, "material": mat("#c9cfd6", metallic=0.95, roughness=0.35, texture="stripes", textureScale=20)},
            {"id": "cuello", "geometry": {"type": "tube", "radius": 0.018, "path": [[0, 0.1, 0], [0, 0.4, 0], [0.04, 0.55, 0.05]], "segments": 10}, "material": steel},
            {"id": "aro", "position": [0.06, 0.66, 0.08], "rotation": [60, 0, 0], "geometry": {"type": "torus", "radius": 0.11, "tube": 0.015, "segments": 28, "rings": 8}, "material": steel},
            {"id": "espejo", "position": [0.06, 0.66, 0.08], "rotation": [60, 0, 0], "geometry": {"type": "cylinder", "radius": 0.105, "height": 0.012, "segments": 28}, "material": mat("#eef6ff", metallic=1, roughness=0.03)}]})
items.append({"id": "instrumental.explorador_dental", "name": "Explorador dental", "tags": ["dentista", "explorador", "sonda", "dental", "caries"],
  "description": "Sonda exploradora con punta curva (uso ilustrativo, educativo).", "params": {}, "previewDistance": 2.6,
  "nodes": [{"id": "mango", "position": [0, -0.5, 0], "geometry": {"type": "cylinder", "radius": 0.05, "height": 1.2, "segments": 16}, "material": mat("#c9cfd6", metallic=0.95, roughness=0.35, texture="stripes", textureScale=20)},
            {"id": "punta", "geometry": {"type": "tube", "radius": 0.016, "radiusTop": 0.003, "path": [[0, 0.1, 0], [0, 0.45, 0], [0.06, 0.62, 0], [0.16, 0.62, 0], [0.18, 0.52, 0]], "segments": 10}, "material": steel}]})
items.append({"id": "instrumental.aposito", "name": "Apósito / gasa", "tags": ["gasa", "apósito", "vendaje", "herida", "curita"],
  "description": "Gasa estéril doblada. Parámetro: color.", "params": {"color": "#f7f7f2"}, "previewDistance": 2.4,
  "nodes": [{"id": "gasa", "geometry": {"type": "roundedBox", "width": 1.0, "height": 0.06, "depth": 0.8, "cornerRadius": 0.025}, "material": mat("$color", texture="fabric", textureScale=6, roughness=0.95)}]})
json.dump({"category": "instrumental", "label": "Instrumental médico (ilustrativo)", "items": items}, open(sys.argv[1], "w"), ensure_ascii=False, indent=1)
print(len(items))
