import json, math, sys
out = sys.argv[1]

def mat(color, **k):
    d = {"color": color}; d.update(k); return d
def tissue(id, y, h, color, tex, ampT, ampB, seedT, seedB, w=3.0, d=1.4, freq=2.2, x=0.0, ts=2.0, extra=None):
    m = mat(color, texture=tex, textureScale=ts, roughness=0.62)
    if extra: m.update(extra)
    return {"id": id, "position": [x, y, 0], "geometry": {"type": "tissue", "width": w, "height": h, "depth": d,
            "amplitude": ampT, "amplitudeBottom": ampB, "frequency": freq, "seed": seedT, "seedBottom": seedB, "segments": 72},
            "material": m}

# --- Perfil del glóbulo rojo (ecuación de Evans–Fung), radio 0.5
def rbc_profile(n=14):
    C0, C2, C4 = 0.81/3.91, 7.83/3.91, -4.39/3.91
    R = 0.5
    top = []
    for i in range(n + 1):
        u = i / n
        rr = u
        z = math.sqrt(max(0.0, 1 - rr*rr)) * (C0 + C2*rr*rr + C4*rr**4) * 0.5 * R
        top.append([round(rr*R, 4), round(z/1.0, 4)])
    top[-1] = [R, 0.0]
    bottom = [[r, -y] for r, y in reversed(top[:-1])]
    return [[0.0, top[0][1]]] + top[1:] + bottom

def skin_layers(prefix, w, x=0.0, inflam=False):
    ext = {"emissive": "#ff4a3d", "emissiveIntensity": "$inflamacion"} if inflam else None
    return [
        tissue(prefix+"epidermis", 0.62, 0.16, "$piel", "epithelium", 0.015, 0.06, 2, 7, w=w, x=x, ts=3),
        tissue(prefix+"dermis", 0.23, 0.62, "#e8a39a", "collagen", 0.06, 0.04, 7, 9, w=w, x=x, extra=ext),
        tissue(prefix+"hipodermis", -0.43, 0.7, "#f3dc9a", "fat", 0.04, 0.0, 9, 1, w=w, x=x),
    ]

items = []
# 1. Piel en corte
skin = skin_layers("", 3.0, inflam=True)
skin += [
    {"id": "arteria", "geometry": {"type": "branch", "radius": 0.045, "radiusTop": 0.035, "path": [[-1.5, -0.02, 0.69], [0.0, 0.03, 0.69], [1.5, -0.05, 0.69]],
     "count": 4, "levels": 1, "branchLength": 0.12, "planar": True, "seed": 3, "segments": 24}, "material": mat("#c8323a", roughness=0.35, rim=0.2)},
    {"id": "vena", "geometry": {"type": "branch", "radius": 0.055, "radiusTop": 0.045, "path": [[-1.5, -0.16, 0.69], [0.1, -0.12, 0.69], [1.5, -0.17, 0.69]],
     "count": 3, "levels": 1, "branchLength": 0.1, "planar": True, "seed": 5, "segments": 24}, "material": mat("#3550a8", roughness=0.4, rim=0.2)},
    {"id": "nervio", "geometry": {"type": "tube", "radius": 0.028, "path": [[-1.5, -0.3, 0.69], [-0.4, -0.26, 0.69], [0.6, 0.0, 0.69], [1.1, 0.42, 0.69]], "segments": 16},
     "material": mat("#f2d15c", roughness=0.45, emissive="#ffd84a", emissiveIntensity=0.15)},
    {"id": "foliculo", "position": [-0.55, 0.0, 0.62], "geometry": {"type": "lathe", "cut": True, "segments": 28,
     "profile": [[0.07, 0.72], [0.075, 0.45], [0.08, 0.2], [0.1, 0.02], [0.13, -0.1], [0.12, -0.2], [0.06, -0.26], [0.0, -0.27]]},
     "material": mat("#d98f80", texture="epithelium", textureScale=4, roughness=0.5)},
    {"id": "papila", "position": [-0.55, -0.19, 0.64], "scale": [1, 1.2, 0.6], "geometry": {"type": "blob", "radius": 0.055, "amplitude": 0.1, "seed": 4},
     "material": mat("#c0505a", roughness=0.4)},
    {"id": "pelo", "geometry": {"type": "tube", "radius": 0.022, "radiusTop": 0.016, "path": [[-0.55, -0.15, 0.645], [-0.55, 0.4, 0.645], [-0.52, 0.85, 0.62], [-0.38, 1.35, 0.55], [-0.2, 1.7, 0.5]], "segments": 18},
     "material": mat("$pelo", roughness=0.35, metallic=0.1)},
    {"id": "glandula_sebacea", "position": [-0.4, 0.38, 0.6], "scale": [1, 0.8, 0.7], "geometry": {"type": "blob", "radius": 0.09, "amplitude": 0.25, "frequency": 3, "seed": 6, "cut": True},
     "material": mat("#f2d27a", texture="fat", textureScale=6, roughness=0.5)},
    {"id": "musculo_erector", "geometry": {"type": "tube", "radius": 0.016, "path": [[-0.47, 0.2, 0.67], [-0.25, 0.38, 0.68], [-0.05, 0.53, 0.68]], "segments": 12},
     "material": mat("#b8434a", texture="muscle", textureScale=4)},
    {"id": "glandula_sudoripara", "position": [0.75, -0.08, 0.64], "geometry": {"type": "helix", "radius": 0.06, "height": 0.12, "turns": 3, "tube": 0.02, "segments": 24},
     "material": mat("#e9c3c8", roughness=0.4)},
    {"id": "conducto_sudor", "geometry": {"type": "tube", "radius": 0.016, "path": [[0.75, -0.02, 0.66], [0.72, 0.3, 0.68], [0.78, 0.58, 0.68], [0.75, 0.71, 0.66]], "segments": 12},
     "material": mat("#e9c3c8", roughness=0.4)},
]
items.append({"id": "histologia.piel_corte", "name": "Piel en corte (3 capas)",
  "tags": ["piel", "epidermis", "dermis", "hipodermis", "grasa", "folículo", "pelo", "corte", "herida", "glándula"],
  "description": "Bloque de piel cortado: epidermis, dermis (colágeno) e hipodermis (grasa), con arteria, vena, nervio, folículo con pelo, glándula sebácea, músculo erector y glándula sudorípara en la cara de corte. Parámetros: piel (color), pelo (color), inflamacion (0..2: enrojecimiento de la dermis).",
  "params": {"piel": "#e8b896", "pelo": "#3b2a20", "inflamacion": 0},
  "previewDistance": 4.2, "previewHeight": 0.2, "nodes": skin})

# 2. Mitad de piel (bordes de una herida)
items.append({"id": "histologia.piel_mitad", "name": "Borde de piel (mitad del bloque)",
  "tags": ["piel", "herida", "corte", "borde", "cicatriz"],
  "description": "Medio bloque de piel en capas (1,3 de ancho). Dos copias enfrentadas forman los bordes de una herida; anima su posición para mostrar cómo se cierra. Parámetros: piel, inflamacion.",
  "params": {"piel": "#e8b896", "inflamacion": 0},
  "previewDistance": 3.4, "previewHeight": 0.2, "nodes": skin_layers("", 1.3, inflam=True)})

# 3. Folículo piloso en detalle
fol = [
  {"id": "tejido", "position": [0, -0.1, -0.55], "geometry": {"type": "tissue", "width": 2.6, "height": 2.4, "depth": 0.5, "amplitude": 0.03, "amplitudeBottom": 0, "frequency": 1.5, "seed": 12, "segments": 48},
   "material": mat("#eab1a5", texture="collagen", textureScale=2, roughness=0.65, emissive="#ff3b30", emissiveIntensity="$inflamacion")},
  {"id": "vaina_externa", "geometry": {"type": "lathe", "cut": True, "segments": 40,
   "profile": [[0.2, 1.1], [0.21, 0.6], [0.22, 0.1], [0.27, -0.45], [0.36, -0.75], [0.33, -0.95], [0.2, -1.07], [0.0, -1.1]]},
   "material": mat("#d98a7c", texture="epithelium", textureScale=3, roughness=0.5, emissive="#ff3b30", emissiveIntensity="$inflamacion")},
  {"id": "vaina_interna", "position": [0, 0, 0.004], "geometry": {"type": "lathe", "cut": True, "segments": 36,
   "profile": [[0.13, 1.1], [0.13, 0.4], [0.15, -0.3], [0.22, -0.7], [0.2, -0.88], [0.1, -0.96], [0.0, -0.97]]},
   "material": mat("#f0c3a5", texture="epithelium", textureScale=5, roughness=0.5)},
  {"id": "papila_dermica", "position": [0, -0.86, 0.01], "scale": [1, 1.25, 0.4], "geometry": {"type": "blob", "radius": 0.12, "amplitude": 0.1, "seed": 8},
   "material": mat("#c24a55", roughness=0.4, emissive="#ff4a3d", emissiveIntensity=0.15)},
  {"id": "tallo", "geometry": {"type": "tube", "radius": 0.07, "radiusTop": 0.06, "path": [[0, -0.7, 0.02], [0, 0.3, 0.02], [0.02, 1.2, 0.02], [0.12, 1.8, 0.0], [0.35, 2.2, -0.05]], "segments": 20},
   "material": mat("$pelo", roughness=0.3, metallic=0.1)},
  {"id": "glandula_sebacea", "position": [0.36, 0.35, 0], "scale": [1, 0.75, 0.5], "geometry": {"type": "blob", "radius": 0.22, "amplitude": 0.22, "frequency": 2.6, "seed": 9, "cut": True},
   "material": mat("#f2d27a", texture="fat", textureScale=5, roughness=0.45)},
  {"id": "musculo_erector", "geometry": {"type": "tube", "radius": 0.04, "path": [[0.24, -0.25, 0.02], [0.6, 0.1, 0.0], [1.0, 0.6, -0.05], [1.2, 1.05, -0.1]], "segments": 14},
   "material": mat("#b8434a", texture="muscle", textureScale=3)},
  {"id": "halo_inflamacion", "position": [0, -0.2, 0], "scale": [1, 1.6, 0.5], "geometry": {"type": "sphere", "radius": 0.75, "segments": 32, "rings": 20},
   "material": mat("#ff5a4a", opacity="$halo", unlit=True, emissive="#ff5a4a", emissiveIntensity=0.6)},
]
items.append({"id": "histologia.foliculo", "name": "Folículo piloso (corte)",
  "tags": ["folículo", "pelo", "foliculitis", "glándula sebácea", "inflamación", "poro"],
  "description": "Folículo piloso abierto por la mitad: vaina externa e interna, papila dérmica, tallo del pelo, glándula sebácea y músculo erector. Parámetros: pelo (color), inflamacion (0..2: enrojecimiento), halo (0..0.4: zona inflamada translúcida).",
  "params": {"pelo": "#3b2a20", "inflamacion": 0, "halo": 0},
  "previewDistance": 5, "previewHeight": 0.2, "nodes": fol})

# 4. Células de la sangre
rbc = {"type": "lathe", "profile": rbc_profile(), "segments": 32}
items.append({"id": "histologia.globulo_rojo", "name": "Glóbulo rojo",
  "tags": ["glóbulo rojo", "eritrocito", "sangre", "hemoglobina", "oxígeno"],
  "description": "Eritrocito con su forma bicóncava real (perfil de Evans–Fung). Parámetro: color.",
  "params": {"color": "#c4262e"}, "previewDistance": 1.8,
  "nodes": [{"id": "eritrocito", "rotation": [70, 0, 0], "geometry": rbc, "material": mat("$color", roughness=0.32, rim=0.35, rimColor="#ff8a8a")}]})
items.append({"id": "histologia.globulos_rojos", "name": "Flujo de glóbulos rojos",
  "tags": ["sangre", "glóbulos rojos", "vaso", "circulación", "flujo"],
  "description": "Grupo de eritrocitos con orientaciones variadas que giran lentamente (anima la posición del nodo para el flujo). Parámetros: color, cantidad.",
  "params": {"color": "#c4262e", "cantidad": 40}, "previewDistance": 4,
  "nodes": [{"id": "eritrocitos", "geometry": rbc, "instances": {"count": "$cantidad", "distribution": "box", "size": [3.2, 0.9, 0.9], "scaleMin": 0.32, "scaleMax": 0.38, "spin": 25, "seed": 4},
             "material": mat("$color", roughness=0.32, rim=0.3, rimColor="#ff8a8a")}]})
items.append({"id": "histologia.globulo_blanco", "name": "Glóbulo blanco (neutrófilo)",
  "tags": ["glóbulo blanco", "neutrófilo", "leucocito", "defensas", "inmunidad", "pus", "inflamación"],
  "description": "Neutrófilo translúcido con su núcleo multilobulado visible y superficie rugosa. Parámetro: color.",
  "params": {"color": "#efe9f2"}, "previewDistance": 2.2,
  "nodes": [
    {"id": "citoplasma", "geometry": {"type": "blob", "radius": 0.5, "amplitude": 0.08, "frequency": 7, "seed": 14},
     "material": mat("$color", opacity=0.55, roughness=0.5, rim=0.6, rimColor="#c8b8ff")},
    {"id": "lobulo1", "position": [-0.17, 0.06, 0], "geometry": {"type": "blob", "radius": 0.15, "amplitude": 0.15, "seed": 15}, "material": mat("#6b3fa0", roughness=0.5)},
    {"id": "lobulo2", "position": [0.02, 0.14, 0.05], "geometry": {"type": "blob", "radius": 0.14, "amplitude": 0.15, "seed": 16}, "material": mat("#6b3fa0", roughness=0.5)},
    {"id": "lobulo3", "position": [0.18, -0.02, -0.03], "geometry": {"type": "blob", "radius": 0.14, "amplitude": 0.15, "seed": 17}, "material": mat("#6b3fa0", roughness=0.5)},
    {"id": "union", "geometry": {"type": "tube", "radius": 0.04, "path": [[-0.17, 0.06, 0], [0.02, 0.14, 0.05], [0.18, -0.02, -0.03]], "segments": 10}, "material": mat("#6b3fa0", roughness=0.5)},
  ]})
items.append({"id": "histologia.neutrofilos", "name": "Acumulación de neutrófilos (pus)",
  "tags": ["neutrófilos", "pus", "inflamación", "infección", "defensas", "pústula"],
  "description": "Cúmulo de glóbulos blancos (como en una pústula). Parámetros: cantidad, radio.",
  "params": {"cantidad": 28, "radio": 0.55}, "previewDistance": 2.8,
  "nodes": [{"id": "neutrofilos", "geometry": {"type": "blob", "radius": 0.11, "amplitude": 0.12, "frequency": 6, "seed": 21},
             "instances": {"count": "$cantidad", "distribution": "sphere", "radius": "$radio", "scaleMin": 0.8, "scaleMax": 1.2, "spin": 8, "seed": 6},
             "material": mat("#f1ead8", roughness=0.55, rim=0.5, rimColor="#e6d9ff")}]})
items.append({"id": "histologia.plaquetas", "name": "Plaquetas",
  "tags": ["plaquetas", "coágulo", "sangre", "herida", "hemostasia"],
  "description": "Plaquetas activadas (fragmentos celulares pequeños e irregulares). Parámetro: cantidad.",
  "params": {"cantidad": 24}, "previewDistance": 2.6,
  "nodes": [{"id": "plaquetas", "geometry": {"type": "blob", "radius": 0.05, "amplitude": 0.35, "frequency": 3, "seed": 22},
             "instances": {"count": "$cantidad", "distribution": "box", "size": [2.0, 0.8, 0.8], "scaleMin": 0.7, "scaleMax": 1.3, "spin": 20, "seed": 8},
             "material": mat("#e9c46a", roughness=0.5, rim=0.3)}]})
items.append({"id": "histologia.bacterias", "name": "Bacterias (cocos en racimo)",
  "tags": ["bacterias", "estafilococo", "infección", "foliculitis", "microbio"],
  "description": "Cocos agrupados en racimos irregulares (morfología de estafilococo, ilustrativa). Parámetros: color, cantidad.",
  "params": {"color": "#d9b23a", "cantidad": 36}, "previewDistance": 1.6,
  "nodes": [{"id": "cocos", "geometry": {"type": "sphere", "radius": 0.05, "segments": 16, "rings": 10},
             "instances": {"count": "$cantidad", "distribution": "cluster", "radius": 0.22, "scaleMin": 0.9, "scaleMax": 1.1, "seed": 9},
             "material": mat("$color", roughness=0.4, rim=0.4, rimColor="#fff1a8")}]})

# 5. Coágulo, fibrina, costra
fib = lambda id, rot, seed: {"id": id, "rotation": rot, "geometry": {"type": "bundle", "width": 2.4, "radius": 0.45, "tube": 0.008, "count": 14, "amplitude": 0.22, "frequency": 3.5, "seed": seed},
                             "material": mat("#f4e6d6", roughness=0.4, rim=0.3)}
items.append({"id": "histologia.fibrina", "name": "Red de fibrina",
  "tags": ["fibrina", "coágulo", "herida", "cicatrización", "hemostasia"],
  "description": "Malla de hebras de fibrina que estabiliza el coágulo.", "params": {}, "previewDistance": 3,
  "nodes": [fib("fibrina_a", [0, 0, 20], 1), fib("fibrina_b", [0, 40, -35], 2), fib("fibrina_c", [30, 90, 70], 3)]})
items.append({"id": "histologia.coagulo", "name": "Coágulo (fibrina + células)",
  "tags": ["coágulo", "sangre", "herida", "fibrina", "plaquetas"],
  "description": "Coágulo: red de fibrina con glóbulos rojos y plaquetas atrapados. Parámetro: cantidad (glóbulos).",
  "params": {"cantidad": 30}, "previewDistance": 3.4,
  "nodes": [fib("fibrina_a", [0, 0, 20], 1), fib("fibrina_b", [0, 40, -35], 2), fib("fibrina_c", [30, 90, 70], 3),
            {"id": "eritrocitos", "geometry": rbc, "instances": {"count": "$cantidad", "distribution": "sphere", "radius": 0.9, "scaleMin": 0.28, "scaleMax": 0.34, "seed": 11},
             "material": mat("#9e1019", roughness=0.35, rim=0.2, rimColor="#ff6b6b")},
            {"id": "plaquetas", "geometry": {"type": "blob", "radius": 0.04, "amplitude": 0.35, "frequency": 3, "seed": 22},
             "instances": {"count": 18, "distribution": "sphere", "radius": 0.9, "seed": 12}, "material": mat("#e9c46a", roughness=0.5)}]})
items.append({"id": "histologia.costra", "name": "Costra",
  "tags": ["costra", "herida", "cicatrización", "postilla"],
  "description": "Costra seca y rugosa sobre una herida (sangre y fibrina secas). Parámetro: color.",
  "params": {"color": "#5a1d14"}, "previewDistance": 2.6,
  "nodes": [{"id": "costra", "scale": [1.3, 0.22, 0.7], "geometry": {"type": "rock", "radius": 0.5, "amplitude": 0.18, "frequency": 3, "seed": 31},
             "material": mat("$color", texture="rock", textureScale=3, roughness=0.92)}]})

# 6. Células del tejido conectivo
spindle = [[0.0, 0.6], [0.05, 0.45], [0.11, 0.2], [0.13, 0.0], [0.11, -0.2], [0.05, -0.45], [0.0, -0.6]]
items.append({"id": "histologia.fibroblasto", "name": "Fibroblasto",
  "tags": ["fibroblasto", "colágeno", "cicatriz", "herida", "célula", "tejido conectivo"],
  "description": "Célula fusiforme que fabrica colágeno, con núcleo alargado y prolongaciones. Parámetro: color.",
  "params": {"color": "#f1b9a6"}, "previewDistance": 2.4,
  "nodes": [{"id": "cuerpo", "rotation": [0, 0, 90], "geometry": {"type": "lathe", "profile": spindle, "segments": 24}, "material": mat("$color", opacity=0.8, roughness=0.5, rim=0.4)},
            {"id": "nucleo", "rotation": [0, 0, 90], "scale": [0.5, 1, 0.5], "geometry": {"type": "sphere", "radius": 0.18, "segments": 20, "rings": 12}, "material": mat("#7a4c9e", roughness=0.5)},
            {"id": "prolongaciones", "geometry": {"type": "branch", "radius": 0.035, "radiusTop": 0.01, "path": [[-0.55, 0, 0], [-0.85, 0.08, 0.02], [-1.1, 0.02, 0]], "count": 2, "levels": 1, "branchLength": 0.5, "seed": 3}, "material": mat("$color", roughness=0.5)},
            {"id": "prolongaciones2", "geometry": {"type": "branch", "radius": 0.035, "radiusTop": 0.01, "path": [[0.55, 0, 0], [0.85, -0.06, 0.02], [1.1, 0.04, 0]], "count": 2, "levels": 1, "branchLength": 0.5, "seed": 4}, "material": mat("$color", roughness=0.5)}]})
items.append({"id": "histologia.macrofago", "name": "Macrófago",
  "tags": ["macrófago", "defensas", "inflamación", "limpieza", "fagocitosis", "herida"],
  "description": "Macrófago irregular con pseudópodos que engloba restos y microbios. Parámetro: color.",
  "params": {"color": "#e3cdb8"}, "previewDistance": 2.6,
  "nodes": [{"id": "cuerpo", "geometry": {"type": "blob", "radius": 0.45, "amplitude": 0.3, "frequency": 2.3, "seed": 41}, "material": mat("$color", texture="skin", textureScale=3, roughness=0.55, rim=0.5, rimColor="#ffe9d6")},
            {"id": "seudopodos", "geometry": {"type": "branch", "radius": 0.07, "radiusTop": 0.02, "path": [[0.2, 0.1, 0.1], [0.7, 0.2, 0.2], [1.0, 0.1, 0.1]], "count": 3, "levels": 1, "branchLength": 0.6, "seed": 6}, "material": mat("$color", roughness=0.55)},
            {"id": "nucleo", "position": [-0.08, 0.05, 0.12], "geometry": {"type": "blob", "radius": 0.16, "amplitude": 0.2, "seed": 43}, "material": mat("#7a4c9e", roughness=0.5)}]})
items.append({"id": "histologia.colageno", "name": "Fibras de colágeno",
  "tags": ["colágeno", "cicatriz", "dermis", "fibras", "tejido conectivo"],
  "description": "Haz de fibras de colágeno onduladas. Parámetro: color.",
  "params": {"color": "#f4e2d4"}, "previewDistance": 3,
  "nodes": [{"id": "haz", "geometry": {"type": "bundle", "width": 2.6, "radius": 0.4, "tube": 0.035, "count": 24, "amplitude": 0.06, "frequency": 3, "seed": 5},
             "material": mat("$color", texture="collagen", textureScale=4, roughness=0.5, rim=0.25)}]})

# 7. Vasos
items.append({"id": "histologia.capilar", "name": "Capilar con glóbulos rojos",
  "tags": ["capilar", "vaso", "sangre", "circulación", "inflamación"],
  "description": "Capilar translúcido con glóbulos rojos en su interior. Parámetro: pared (color).",
  "params": {"pared": "#f3a7a0"}, "previewDistance": 3.2,
  "nodes": [{"id": "pared", "geometry": {"type": "tube", "radius": 0.26, "path": [[-1.6, 0, 0], [-0.5, 0.1, 0], [0.5, -0.08, 0], [1.6, 0.05, 0]], "segments": 28},
             "material": mat("$pared", opacity=0.35, doubleSided=True, roughness=0.3, rim=0.6, rimColor="#ffd0cc")},
            {"id": "eritrocitos", "geometry": rbc, "instances": {"count": 9, "distribution": "box", "size": [2.8, 0.08, 0.08], "scaleMin": 0.3, "scaleMax": 0.33, "spin": 15, "seed": 3},
             "material": mat("#c4262e", roughness=0.32, rim=0.3)}]})
def cyl_x(id, r, h, color, tex, ts, x=0.0):
    return {"id": id, "position": [x, 0, 0], "rotation": [0, 0, 90], "geometry": {"type": "cylinder", "radius": r, "height": h, "segments": 40},
            "material": mat(color, texture=tex, textureScale=ts, roughness=0.5)}
items.append({"id": "histologia.arteria_capas", "name": "Arteria por capas",
  "tags": ["arteria", "vaso", "pared", "capas", "circulación"],
  "description": "Arteria mostrada en capas escalonadas: adventicia (colágeno), media (músculo liso) e íntima (endotelio), con la luz llena de sangre.",
  "params": {}, "previewDistance": 4,
  "nodes": [cyl_x("adventicia", 0.5, 1.0, "#f0d2b0", "collagen", 2, x=-0.5), cyl_x("media", 0.42, 2.0, "#d66a6a", "muscle", 3),
            cyl_x("intima", 0.33, 3.0, "#f3c0c0", "epithelium", 4, x=0.5),
            {"id": "luz", "position": [2.005, 0, 0], "rotation": [0, 0, -90], "geometry": {"type": "disk", "radius": 0.25, "segments": 32}, "material": mat("#7a0f16", roughness=0.25)}]})

# 8. Nervio
def myelin(x0, n, gap=0.08, L=0.42, r=0.13, prefix="mielina"):
    out = []
    for i in range(n):
        x = x0 + i * (L + gap)
        out.append({"id": f"{prefix}{i}", "position": [x, 0, 0], "rotation": [0, 0, 90], "geometry": {"type": "capsule", "radius": r, "height": L - 2*r*0.6, "segments": 24, "rings": 12},
                    "material": mat("#f7f1e1", roughness=0.3, rim=0.3, rimColor="#ffffff")})
        out.append({"id": f"{prefix}_schwann{i}", "position": [x, r * 0.92, 0.0], "scale": [1.6, 0.55, 1], "geometry": {"type": "sphere", "radius": 0.05, "segments": 12, "rings": 8},
                    "material": mat("#8a6fc4", roughness=0.5)})
    return out
axon_mat = mat("#f6c445", roughness=0.4, emissive="#ffd84a", emissiveIntensity="$senal")
items.append({"id": "histologia.axon_mielina", "name": "Axón con mielina",
  "tags": ["axón", "mielina", "nervio", "neurona", "Schwann", "señal", "Ranvier"],
  "description": "Axón envuelto por segmentos de mielina (células de Schwann, con su núcleo) separados por nodos de Ranvier. Parámetro: senal (0..3: brillo de la señal).",
  "params": {"senal": 0.3}, "previewDistance": 3.6,
  "nodes": [{"id": "axon", "geometry": {"type": "tube", "radius": 0.05, "path": [[-1.6, 0, 0], [0, 0, 0], [1.6, 0, 0]], "segments": 16}, "material": axon_mat}] + myelin(-1.25, 6)})
nerve = [cyl_x("epineuro", 0.55, 1.1, "#f3e3b5", "collagen", 2, x=-0.6),
         {"id": "fasciculos", "position": [-0.1, 0, 0], "geometry": {"type": "bundle", "width": 2.0, "radius": 0.32, "tube": 0.12, "count": 6, "amplitude": 0.0, "frequency": 1, "seed": 2},
          "material": mat("#f1cf6a", texture="collagen", textureScale=3, roughness=0.5)},
         {"id": "axones", "position": [0.4, 0, 0], "geometry": {"type": "bundle", "width": 2.8, "radius": 0.33, "tube": 0.022, "count": 48, "amplitude": 0.01, "frequency": 2, "seed": 3},
          "material": mat("#fff2c6", roughness=0.4, emissive="#ffe27a", emissiveIntensity="$senal")}]
items.append({"id": "histologia.nervio", "name": "Nervio por capas",
  "tags": ["nervio", "fascículo", "axones", "epineuro", "lesión", "sistema nervioso"],
  "description": "Nervio periférico en capas escalonadas: epineuro, fascículos y axones. Parámetro: senal (brillo).",
  "params": {"senal": 0.2}, "previewDistance": 4, "nodes": nerve})
inj = [{"id": "axon_proximal", "geometry": {"type": "tube", "radius": 0.05, "path": [[-1.7, 0, 0], [-0.9, 0, 0], [-0.32, 0.01, 0]], "segments": 16}, "material": axon_mat},
       {"id": "bulbo", "position": [-0.3, 0.01, 0], "geometry": {"type": "blob", "radius": 0.08, "amplitude": 0.2, "seed": 3}, "material": axon_mat}]
inj += myelin(-1.55, 3)
for i, (x, y, s) in enumerate([(0.32, 0.02, 0.09), (0.47, -0.03, 0.07), (0.66, 0.01, 0.1), (0.85, 0.04, 0.06), (1.02, -0.02, 0.09), (1.22, 0.03, 0.07), (1.4, -0.01, 0.08), (1.58, 0.02, 0.06)]):
    inj.append({"id": f"ovoide{i}", "position": [x, y, 0], "scale": [1.5, 1, 1], "geometry": {"type": "blob", "radius": s, "amplitude": 0.25, "seed": 50 + i}, "material": mat("#efe6cf", roughness=0.4)})
for i, x in enumerate([0.4, 0.75, 1.1, 1.5]):
    inj.append({"id": f"fragmento{i}", "geometry": {"type": "tube", "radius": 0.035, "path": [[x, -0.01, 0.02], [x + 0.12, 0.01, 0.02]], "segments": 10}, "material": mat("#c9a23e", roughness=0.5)})
items.append({"id": "histologia.axon_lesionado", "name": "Axón lesionado (degeneración walleriana)",
  "tags": ["lesión", "nervio", "axón", "degeneración walleriana", "regeneración", "mielina"],
  "description": "Axón cortado: el tramo proximal sigue unido a la neurona; el distal se fragmenta y su mielina forma ovoides (degeneración walleriana). Parámetro: senal (brillo del tramo vivo).",
  "params": {"senal": 0.4}, "previewDistance": 3.8, "nodes": inj})
items.append({"id": "histologia.bandas_bungner", "name": "Bandas de Büngner (guía de Schwann)",
  "tags": ["Schwann", "Büngner", "regeneración", "nervio", "guía"],
  "description": "Columnas de células de Schwann alineadas que guían al axón que vuelve a crecer. Parámetro: color.",
  "params": {"color": "#a98be0"}, "previewDistance": 3.6,
  "nodes": [{"id": f"schwann{i}", "position": [-1.2 + i * 0.48, 0.1 * (-1) ** i, 0.12 * (i % 3 - 1)], "rotation": [0, 0, 90],
             "geometry": {"type": "lathe", "profile": [[0.0, 0.3], [0.05, 0.2], [0.085, 0.0], [0.05, -0.2], [0.0, -0.3]], "segments": 20},
             "material": mat("$color", opacity=0.85, roughness=0.45, rim=0.4)} for i in range(6)]})
items.append({"id": "histologia.cono_crecimiento", "name": "Cono de crecimiento",
  "tags": ["cono de crecimiento", "axón", "regeneración", "nervio", "crecimiento"],
  "description": "Punta del axón que avanza explorando con filopodios. Anima su posición o escala para mostrar el crecimiento. Parámetro: senal.",
  "params": {"senal": 0.8}, "previewDistance": 2,
  "nodes": [{"id": "cono", "scale": [1, 0.7, 1.2], "geometry": {"type": "blob", "radius": 0.14, "amplitude": 0.3, "frequency": 2.5, "seed": 61}, "material": axon_mat},
            {"id": "filopodios", "geometry": {"type": "branch", "radius": 0.025, "radiusTop": 0.006, "path": [[0.05, 0, 0], [0.3, 0.02, 0], [0.45, 0, 0]], "count": 4, "levels": 1, "branchLength": 0.9, "seed": 7}, "material": axon_mat},
            {"id": "axon", "geometry": {"type": "tube", "radius": 0.05, "path": [[-1.4, 0, 0], [-0.6, 0.01, 0], [-0.08, 0, 0]], "segments": 14}, "material": axon_mat}]})

# 9. Músculo y hueso
items.append({"id": "histologia.musculo", "name": "Fascículo muscular",
  "tags": ["músculo", "fibras", "fascículo", "contracción", "estrías"],
  "description": "Fascículo de fibras musculares estriadas con su envoltura. Parámetro: color.",
  "params": {"color": "#b8434a"}, "previewDistance": 3.4,
  "nodes": [{"id": "fibras", "geometry": {"type": "bundle", "width": 2.6, "radius": 0.38, "tube": 0.07, "count": 19, "amplitude": 0.0, "frequency": 1, "seed": 4},
             "material": mat("$color", texture="muscle", textureScale=3, roughness=0.45, rim=0.3)},
            cyl_x("perimisio", 0.5, 1.2, "#f0d9c8", "collagen", 2, x=-0.7)]})
bone_prof = [[0.0, 1.25], [0.22, 1.22], [0.34, 1.1], [0.32, 0.92], [0.17, 0.7], [0.14, 0.2], [0.14, -0.3], [0.17, -0.72], [0.33, -0.95], [0.36, -1.12], [0.22, -1.24], [0.0, -1.27]]
marrow_prof = [[0.0, 0.95], [0.18, 0.9], [0.24, 0.75], [0.1, 0.6], [0.095, 0.0], [0.1, -0.6], [0.24, -0.8], [0.2, -0.98], [0.0, -1.0]]
items.append({"id": "histologia.hueso_corte", "name": "Hueso largo en corte",
  "tags": ["hueso", "fémur", "médula", "corte", "esqueleto", "fractura"],
  "description": "Hueso largo abierto a lo largo: hueso compacto, hueso esponjoso en los extremos y médula en el interior.",
  "params": {}, "previewDistance": 3.6,
  "nodes": [{"id": "compacto", "geometry": {"type": "lathe", "profile": bone_prof, "segments": 40, "cut": True}, "material": mat("#efe6d2", texture="bone", textureScale=2, roughness=0.6)},
            {"id": "medula", "position": [0, 0, 0.004], "geometry": {"type": "lathe", "profile": marrow_prof, "segments": 32, "cut": True}, "material": mat("#c8504a", texture="fat", textureScale=4, roughness=0.5)}]})

json.dump({"category": "histologia", "label": "Histología y microanatomía", "items": items}, open(out, "w"), ensure_ascii=False, indent=1)
print(len(items), "items")
