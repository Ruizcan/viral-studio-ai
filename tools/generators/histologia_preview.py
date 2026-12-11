import json
D={"histologia.arteria_capas":7,"histologia.axon_lesionado":7.5,"histologia.axon_mielina":7,"histologia.bandas_bungner":7,"histologia.capilar":7,"histologia.colageno":6.5,"histologia.cono_crecimiento":3.6,
"histologia.fibroblasto":5.5,"histologia.musculo":6.5,"histologia.nervio":7,"histologia.globulo_rojo":2.8,"histologia.macrofago":3.6,"histologia.neutrofilos":3.6,"histologia.piel_corte":6.5,
"histologia.piel_mitad":4.5,"histologia.hueso_corte":6,"histologia.foliculo":6.5,"histologia.coagulo":4.5,"histologia.fibrina":4.5,"histologia.bacterias":2.2}
p="app/src/main/assets/library/histologia.json"; d=json.load(open(p))
for it in d["items"]:
    if it["id"] in D: it["previewDistance"]=D[it["id"]]
    if it["id"]=="histologia.globulo_rojo": it["nodes"][0]["rotation"]=[35,0,0]
json.dump(d,open(p,"w"),ensure_ascii=False,indent=1)
