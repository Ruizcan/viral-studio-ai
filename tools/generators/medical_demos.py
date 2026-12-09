import json, math, sys, os
outdir = sys.argv[1]
ENV = {"type": "gradient", "top": "#8fd6de", "bottom": "#1d7584", "horizon": "#bdeef2"}
LIGHTS = [
  {"type": "directional", "direction": [-0.45, -0.8, -0.55], "color": "#fffaf2", "intensity": 1.5, "castShadow": True},
  {"type": "point", "position": [2.5, 1.5, 3.5], "color": "#bdf3ff", "intensity": 1.0, "range": 12},
  {"type": "hemisphere", "skyColor": "#eafcff", "groundColor": "#2d7f8a", "intensity": 0.5},
]
DUST = {"id": "motas", "particles": {"count": 70, "emitter": "box", "radius": 3.2, "size": 0.018, "color": "#ffffff", "opacity": 0.45, "speed": 0.06, "lifetime": 7, "seed": 3}}

def cam(d0, d1, h0, h1, a0, a1, target, dur, fov=34, tgt1=None):
    def pos(d, h, a):
        r = math.radians(a); return [round(target[0] + d * math.sin(r), 3), round(target[1] + h, 3), round(target[2] + d * math.cos(r), 3)]
    return {"fov": fov, "keyframes": [
        {"t": 0, "position": pos(d0, h0, a0), "target": target, "easing": "inOutSine"},
        {"t": dur, "position": pos(d1, h1, a1), "target": tgt1 or target}],
        }

def scene(id, name, dur, narration, nodes, camera, texts=(), transition=("crossfade", 0.6)):
    s = {"id": id, "name": name, "durationSeconds": dur, "narration": narration, "environment": ENV, "lights": LIGHTS,
         "camera": camera, "nodes": list(nodes) + [DUST], "texts": list(texts)}
    if transition: s["transition"] = {"type": transition[0], "duration": transition[1]}
    return s

def node(id, comp, pos=(0, 0, 0), rot=(0, 0, 0), scale=1, params=None, **extra):
    n = {"id": id, "position": list(pos), "rotation": list(rot), "scale": scale, "component": comp}
    if params: n["params"] = params
    n.update(extra); return n

def kicker(t, frm=0.2): return {"text": t, "style": "kicker", "y": 0.055, "from": frm, "enter": "fade", "accent": "#0b5f6b"}
def title(t, frm=0.5, y=0.17): return {"text": t, "style": "title", "y": y, "from": frm, "enter": "pop", "color": "#ffffff", "box": "#0b4f5ccc"}
def label(t, frm=0.8, y=0.24): return {"text": t, "style": "label", "y": y, "from": frm, "enter": "rise"}

def project(id, title_, desc, seed, scenes, script, meta):
    return {"schemaVersion": 2, "id": id, "title": title_, "description": desc, "script": script, "style": "medico", "quality": "medio",
            "seed": seed, "meta": meta, "scenes": scenes}

def anim(prop, keys, loop=False): return {"property": prop, "keyframes": [{"t": t, "v": v, "easing": "inOutSine"} for t, v in keys], "loop": loop}

# ---------------------------------------------------------------- HERIDA
W = []
gap0 = 0.55
def edges(gap_from, gap_to, dur, infl=0.0):
    l0, l1 = -(0.65 + gap_from / 2), -(0.65 + gap_to / 2)
    return [node("borde_izq", "histologia.piel_mitad", (l0, 0, 0), params={"inflamacion": infl}, animations=[anim("position.x", [(0, l0), (dur, l1)])]),
            node("borde_der", "histologia.piel_mitad", (-l0, 0, 0), params={"inflamacion": infl}, animations=[anim("position.x", [(0, -l0), (dur, -l1)])])]
W.append(scene("corte", "La herida", 5, "Te haces un corte. En ese mismo instante, tu cuerpo empieza a *repararlo*.",
  edges(0.25, gap0, 1.2) + [node("sangre", "histologia.globulos_rojos", (0, 0.1, 0.1), scale=0.45, params={"cantidad": 26}, animations=[anim("position.y", [(0, -0.3), (5, 0.55)])])],
  cam(4.6, 3.4, 1.4, 1.0, -28, 8, [0, 0.2, 0.2], 5), [kicker("Anatomía en 3D"), title("¿Cómo cicatriza una herida?")], ("fade", 0.5)))
W.append(scene("hemostasia", "Hemostasia", 6, "Primero llega la *hemostasia*: las plaquetas se adhieren a la zona dañada y una red de *fibrina* forma un coágulo que frena la sangre.",
  edges(gap0, gap0, 6) + [node("coagulo", "histologia.coagulo", (0, 0.25, 0.3), scale=0.32, params={"cantidad": 24}, animations=[anim("scale", [(0, [0.05, 0.05, 0.05]), (2.5, [0.32, 0.32, 0.32])])])],
  cam(2.6, 2.0, 0.9, 0.5, 20, -10, [0, 0.3, 0.3], 6), [kicker("Fase 1"), label("Plaquetas + fibrina")]))
W.append(scene("inflamacion", "Inflamación", 6, "Después viene la *inflamación*. Neutrófilos y macrófagos llegan para limpiar los restos y frenar a los microbios.",
  edges(gap0, gap0, 6, infl=0.6) + [node("neutrofilos", "histologia.neutrofilos", (0, 0.2, 0.35), scale=0.45, params={"cantidad": 16, "radio": 0.5}),
   node("macrofago", "histologia.macrofago", (0.05, 0.5, 0.6), scale=0.28, animations=[anim("position.y", [(0, 1.2), (3, 0.5)])])],
  cam(2.4, 1.8, 0.8, 0.6, -15, 12, [0, 0.35, 0.4], 6), [kicker("Fase 2"), label("Defensas en acción")]))
W.append(scene("proliferacion", "Proliferación", 6.5, "En la fase de *proliferación*, los fibroblastos fabrican colágeno nuevo y los bordes de la herida se van acercando.",
  edges(gap0, 0.06, 6.5) + [node("fibroblasto", "histologia.fibroblasto", (0, 0.3, 0.75), rot=(0, 0, 90), scale=0.32),
   node("colageno", "histologia.colageno", (0, 0.15, 0.4), rot=(0, 0, 90), scale=[0.35, 0.35, 0.35], animations=[anim("scale", [(0, [0.05, 0.35, 0.35]), (5, [0.4, 0.35, 0.35])])])],
  cam(3.2, 2.6, 1.2, 0.8, 25, -5, [0, 0.3, 0.3], 6.5), [kicker("Fase 3"), label("Colágeno nuevo")]))
W.append(scene("costra", "La costra", 5, "Arriba, la *costra* protege la herida mientras por debajo se forma tejido nuevo.",
  edges(0.06, 0.0, 5) + [node("costra", "histologia.costra", (0, 0.74, 0.1), scale=[0.55, 0.7, 0.9])],
  cam(4.2, 3.4, 2.2, 1.4, -30, -5, [0, 0.5, 0], 5), [label("Costra: protección temporal", y=0.13)]))
W.append(scene("remodelacion", "Remodelación", 7, "Por último, la *remodelación*, que puede durar hasta un año: el colágeno se reorganiza y la cicatriz se hace más fuerte, pero recupera alrededor del *80 %* de la resistencia original.",
  [node("piel", "histologia.piel_corte", (0, 0, 0)), node("cicatriz", "histologia.colageno", (0.0, 0.27, 0.62), rot=(0, 0, 0), scale=[0.25, 0.25, 0.08], params={"color": "#f7ece4"})],
  cam(5.2, 4.2, 1.6, 1.0, 22, -12, [0, 0.2, 0.2], 7), [kicker("Fase 4"), {"text": "≈ 80 %", "subtitle": "de la resistencia original", "style": "number", "y": 0.2, "from": 3.2, "enter": "pop", "color": "#0b4f5c", "accent": "#0b4f5c"}]))
W.append(scene("cierre", "Cierre", 5, "Por eso una cicatriz nunca es igual que la piel original. Si una herida es profunda o se infecta, consulta a un profesional.",
  [node("piel", "histologia.piel_corte", (0, 0, 0)), node("aposito", "instrumental.aposito", (0.6, 0.9, 0.2), rot=(0, 25, 0), scale=0.6, animations=[anim("position.y", [(0, 2.2), (2, 0.9)])])],
  cam(5.6, 6.2, 2.6, 2.0, -20, 15, [0, 0.4, 0], 5), [{"text": "Contenido educativo · no sustituye una consulta", "style": "caption", "y": 0.12, "from": 0.6, "enter": "fade"}]))
herida = project("cicatriza-herida", "¿Cómo cicatriza una herida?", "Las cuatro fases de la cicatrización: hemostasia, inflamación, proliferación y remodelación.", 21, W,
  [s["narration"] for s in W],
  {"autor": "Viral Studio AI (demo médica)", "tipo": "educativo",
   "fuentes": "StatPearls: Wound Healing Phases (NBK470443) y Physiology, Wound Healing (NBK535406), NCBI Bookshelf.",
   "datos": "Fases solapadas hemostasia-inflamación-proliferación-remodelación; remodelación desde ~día 21 hasta ~1 año; cicatriz ≈ 80 % de la resistencia original (NBK470443).",
   "hipotesis": "Ninguna: todo el contenido es descripción educativa general; los tiempos varían según la persona y la herida.",
   "aviso": "Educativo, no es consejo médico ni instrucciones de tratamiento."})

# ---------------------------------------------------------------- FOLÍCULO
F = []
F.append(scene("gancho", "El granito", 5, "¿Ese granito rojo alrededor de un pelo? Puede ser un *folículo* inflamado.",
  [node("piel", "histologia.piel_corte", (0, 0, 0), params={"inflamacion": 0.35})],
  cam(5.4, 3.2, 2.4, 1.0, 30, -12, [-0.45, 0.6, 0.4], 5), [kicker("Anatomía en 3D"), title("Folículo inflamado")], ("fade", 0.5)))
F.append(scene("foliculo", "El folículo", 6, "Cada pelo nace en un folículo, una pequeña bolsa de la piel con su *glándula sebácea*.",
  [node("foliculo", "histologia.foliculo", (0, 0, 0))],
  cam(5.6, 4.4, 0.6, 0.3, -25, 10, [0, 0.0, 0], 6), [label("Folículo piloso", y=0.13)]))
F.append(scene("bacterias", "Entrada de bacterias", 6, "Si el folículo se irrita, por roce o pequeñas lesiones, pueden entrar bacterias. La más frecuente es *Staphylococcus aureus*.",
  [node("foliculo", "histologia.foliculo", (0, 0, 0), params={"inflamacion": 0.2}),
   node("bacterias", "histologia.bacterias", (0.05, 1.3, 0.25), scale=0.9, animations=[anim("position.y", [(0, 2.2), (5, 0.5)])])],
  cam(2.6, 2.2, 0.4, 0.1, 15, -10, [0, 1.1, 0.1], 6, tgt1=[0, 0.5, 0.1]), [label("Bacterias (ilustrativas)", y=0.13)]))
F.append(scene("defensas", "Respuesta inmune", 6.5, "Tu sistema inmune responde: llegan *neutrófilos* que se acumulan en el folículo. Ese cúmulo es el pus.",
  [node("foliculo", "histologia.foliculo", (0, 0, 0), params={"inflamacion": 1.1, "halo": 0.22}),
   node("neutrofilos", "histologia.neutrofilos", (0, 0.3, 0.2), scale=0.8, params={"cantidad": 26, "radio": 0.45}, animations=[anim("scale", [(0, [0.2, 0.2, 0.2]), (4, [0.8, 0.8, 0.8])])])],
  cam(3.2, 2.4, 0.5, 0.2, -20, 15, [0, 0.3, 0.1], 6.5), [label("Neutrófilos = pus", y=0.13)]))
F.append(scene("pustula", "La pústula", 5.5, "En la superficie se ve un granito rojo, a veces con una punta blanca: la *pústula*.",
  [node("piel", "histologia.piel_corte", (0, 0, 0), params={"inflamacion": 1.0}),
   node("pustula", "histologia.neutrofilos", (-0.55, 0.8, 0.55), scale=0.9, params={"cantidad": 14, "radio": 0.16})],
  cam(2.4, 1.7, 1.2, 0.7, 35, 5, [-0.5, 0.75, 0.45], 5.5), []))
F.append(scene("evolucion", "Evolución", 6, "Los casos leves suelen mejorar solos en pocos días. Si se extiende, duele mucho o se repite, consulta a un profesional.",
  [node("piel", "histologia.piel_corte", (0, 0, 0), params={"inflamacion": 0.0})],
  cam(5.2, 6.0, 2.2, 1.6, -20, 20, [0, 0.4, 0.2], 6), [{"text": "Contenido educativo · no sustituye una consulta", "style": "caption", "y": 0.12, "from": 0.6, "enter": "fade"}]))
foliculo = project("foliculo-inflamado", "¿Qué ocurre cuando se inflama un folículo piloso?", "Foliculitis: bacterias, neutrófilos y pústula, explicados en 3D.", 33, F,
  [s["narration"] for s in F],
  {"autor": "Viral Studio AI (demo médica)", "tipo": "educativo",
   "fuentes": "StatPearls: Folliculitis (NBK547754), NCBI Bookshelf; MSD Manual Professional: Folliculitis.",
   "datos": "Folículo infectado/inflamado que forma pústula o pápula; la causa más común es la foliculitis bacteriana superficial por S. aureus; en la biopsia se ven neutrófilos en el folículo; los casos leves suelen resolverse solos en días (NBK547754).",
   "hipotesis": "Ninguna. La forma de las bacterias y las células es ilustrativa, no a escala.",
   "aviso": "Educativo, no es diagnóstico ni tratamiento. Hay otras causas (hongos, Pseudomonas, pelos encarnados) no mostradas."})

# ---------------------------------------------------------------- NERVIO
N = []
diag = (0, 0, 62)
N.append(scene("gancho", "Pregunta", 5, "¿Un nervio cortado puede volver a crecer? En los nervios periféricos, a veces *sí*.",
  [node("nervio", "histologia.nervio", (0, 0.2, 0), rot=diag, params={"senal": 0.6})],
  cam(7.5, 6.2, 0.8, 0.3, -30, 10, [0, 0.2, 0], 5), [kicker("Anatomía en 3D"), title("¿Un nervio se regenera?")], ("fade", 0.5)))
N.append(scene("axon", "El axón", 6, "Un nervio está formado por muchos *axones*: prolongaciones de las neuronas envueltas en mielina, que llevan la señal.",
  [node("axon", "histologia.axon_mielina", (0, 0.2, 0), rot=diag, params={"senal": 1.6})],
  cam(6.8, 5.6, 0.5, 0.2, 25, -5, [0, 0.2, 0], 6), [label("Axón + mielina", y=0.13)]))
N.append(scene("lesion", "La lesión", 6, "Si el nervio se corta, el tramo separado de la neurona se degenera. Se llama *degeneración walleriana*.",
  [node("lesion", "histologia.axon_lesionado", (0, 0.2, 0), rot=diag, params={"senal": 0.6})],
  cam(7.0, 5.4, 0.6, 0.2, -20, 10, [0, 0.2, 0], 6), [label("Degeneración walleriana", y=0.13)], ("flash", 0.4)))
N.append(scene("limpieza", "Limpieza", 6, "Macrófagos y células de Schwann retiran los restos de mielina para dejar el camino libre.",
  [node("lesion", "histologia.axon_lesionado", (0, 0.2, 0), rot=diag, params={"senal": 0.5}),
   node("macrofago", "histologia.macrofago", (0.55, 1.05, 0.35), scale=0.3, animations=[anim("position", [(0, [1.4, 1.4, 0.4]), (4, [0.45, 0.95, 0.35])])])],
  cam(3.0, 2.4, 0.5, 0.3, 20, -5, [0.35, 0.8, 0], 6), [label("Limpieza de restos", y=0.13)]))
N.append(scene("guia", "Bandas de Büngner", 6, "Luego las *células de Schwann* se alinean y forman un túnel guía, llamado bandas de Büngner.",
  [node("bandas", "histologia.bandas_bungner", (0, 0.2, 0), rot=diag)],
  cam(6.6, 5.4, 0.6, 0.3, -25, 5, [0, 0.2, 0], 6), [label("Túnel guía", y=0.13)]))
N.append(scene("crecimiento", "Crecimiento", 7, "Desde el extremo vivo brota un *cono de crecimiento* que avanza muy despacio: aproximadamente de 1 a 3 milímetros al día, según la zona.",
  [node("bandas", "histologia.bandas_bungner", (0, 0.2, 0), rot=diag),
   {"id": "avance", "rotation": list(diag), "position": [0, 0.2, 0], "children": [
     node("cono", "histologia.cono_crecimiento", (-1.4, 0, 0), params={"senal": 1.4}, animations=[anim("position.x", [(0, -1.4), (6.5, 1.0)])])]}],
  cam(6.4, 5.2, 0.5, 0.2, 20, -10, [0, 0.2, 0], 7), [{"text": "1–3 mm", "subtitle": "por día (aprox.)", "style": "number", "y": 0.18, "from": 3.0, "enter": "pop", "color": "#0b4f5c", "accent": "#0b4f5c"}]))
N.append(scene("limites", "Límites", 6, "No siempre se recupera todo: cuanto más larga es la espera, más difícil es. Y en el cerebro y la médula, la regeneración es mucho más limitada.",
  [node("nervio", "histologia.nervio", (0, 0.2, 0), rot=diag, params={"senal": 0.3}), node("cerebro", "anatomia.cerebro", (1.0, 1.4, -1.2), scale=0.5)],
  cam(8.0, 8.8, 1.0, 1.4, -15, 15, [0.2, 0.5, -0.3], 6), [{"text": "Contenido educativo · no sustituye una consulta", "style": "caption", "y": 0.12, "from": 0.6, "enter": "fade"}]))
nervio = project("nervio-regeneracion", "¿Cómo se regenera un nervio lesionado?", "Degeneración walleriana, bandas de Büngner y cono de crecimiento en un nervio periférico.", 45, N,
  [s["narration"] for s in N],
  {"autor": "Viral Studio AI (demo médica)", "tipo": "educativo",
   "fuentes": "StatPearls: Peripheral Nerve Injury (NBK562304 / NBK559108), NCBI Bookshelf; Gordon T., Neurotherapeutics 2016 (doi 10.1007/s13311-015-0415-1); Jessen & Mirsky, J Physiol 2016 (PMC4061866) sobre células de Schwann reparadoras.",
   "datos": "Degeneración del segmento distal (walleriana); células de Schwann forman bandas de Büngner que guían los brotes; ritmo de regeneración citado ~1 mm/día como regla clínica y 1–3 mm/día según la zona; la denervación prolongada reduce el apoyo de las células de Schwann.",
   "hipotesis": "Ninguna presentada como hecho. La velocidad es una aproximación clínica que varía entre fuentes.",
   "aviso": "Educativo, no es consejo médico."})

for p in (herida, foliculo, nervio):
    json.dump(p, open(os.path.join(outdir, p["id"] + ".json"), "w"), ensure_ascii=False, indent=1)
    print(p["id"], sum(s["durationSeconds"] for s in p["scenes"]))
