#!/usr/bin/env python3
"""
StarGVR : noms des étoiles brillantes et fiches des constellations, d'après d3-celestial
(licence BSD, https://github.com/ofrohn/d3-celestial) : stars.6.json, starnames.json,
constellations.json, constellations.lines.json.

Sorties (dossier assets/ciel) :
- etoiles_noms.bin : étoiles jusqu'à la magnitude 4,5 : direction (repère du jeu), magnitude,
  nom (français si connu, sinon désignation de Bayer + génitif latin) et constellation ;
- constellations_info.tsv : une ligne par constellation, dans l'ordre de constellations.bin :
  abréviation, nom français, nom latin, génitif, noms anglais / allemand / italien / espagnol,
  ascension droite et déclinaison du centre (degrés).
Usage : make_star_info.py <dossier json> <dossier assets/ciel>
"""
import json
import math
import struct
import sys


def vec(ra, dec):
    ra, dec = math.radians(ra), math.radians(dec)
    return (math.cos(dec) * math.cos(ra), math.sin(dec), -math.cos(dec) * math.sin(ra))


def main(src, out):
    cons = {f["id"]: f["properties"] for f in json.load(open(f"{src}/constellations.json"))["features"]}
    names = json.load(open(f"{src}/starnames.json"))
    rows = []
    for f in json.load(open(f"{src}/stars.6.json"))["features"]:
        mag = f["properties"]["mag"]
        if mag > 4.5:
            continue
        n = names.get(str(f["id"]), {})
        c = n.get("c", "")
        label = n.get("fr") or n.get("name") or ""
        if not label and n.get("bayer") and c in cons:
            label = n["bayer"] + " " + cons[c].get("gen", c)
        if not label and n.get("flam") and c in cons:
            label = n["flam"] + " " + cons[c].get("gen", c)
        if not label:
            continue
        rows.append((vec(*f["geometry"]["coordinates"]), mag, label, c))
    rows.sort(key=lambda r: r[1])
    with open(f"{out}/etoiles_noms.bin", "wb") as o:
        o.write(struct.pack(">i", len(rows)))
        for v, mag, label, c in rows:
            b = label.encode("utf-8")
            cb = c.encode("utf-8")
            o.write(struct.pack(">4f", *v, mag))
            o.write(struct.pack(">H", len(b)) + b + struct.pack(">H", len(cb)) + cb)
    with open(f"{out}/constellations_info.tsv", "w", encoding="utf-8") as o:
        for f in json.load(open(f"{src}/constellations.lines.json"))["features"]:
            p = cons.get(f["id"], {})
            disp = p.get("display", [0, 0])
            o.write("\t".join([f["id"], p.get("fr", ""), p.get("la", p.get("name", "")), p.get("gen", ""),
                               p.get("en", ""), p.get("de", ""), p.get("it", ""), p.get("es", ""),
                               str(disp[0] % 360), str(disp[1])]) + "\n")
    print(len(rows), "étoiles nommées")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
