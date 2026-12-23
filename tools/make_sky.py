#!/usr/bin/env python3
"""
Prépare la carte du ciel de BlasterGVR à partir des données de d3-celestial (licence BSD,
https://github.com/ofrohn/d3-celestial) : étoiles (position, éclat,
couleur d'après l'indice B-V) et lignes / noms des constellations.

Usage : make_sky.py <dossier des .json d3-celestial> <dossier assets/ciel de sortie> [8]

Avec « 8 » (StarGVR et StarAR) : catalogue jusqu'à la magnitude 8, et le dernier champ de chaque
étoile est sa magnitude au lieu de sa taille à l'écran ; les étoiles sont triées par éclat.

Repère du jeu : y = pôle nord céleste, x = ascension droite 0 h, z = -(AD 6 h) (main droite).
"""
import json
import math
import struct
import sys


def vec(ra_deg, dec_deg):
    ra, dec = math.radians(ra_deg), math.radians(dec_deg)
    return (math.cos(dec) * math.cos(ra), math.sin(dec), -math.cos(dec) * math.sin(ra))


def bv_to_rgb(bv):
    """Couleur approximative d'une étoile d'après son indice B-V (température de Ballesteros)."""
    bv = max(-0.4, min(2.0, bv))
    t = 4600 * (1 / (0.92 * bv + 1.7) + 1 / (0.92 * bv + 0.62))
    # Corps noir simplifié (Tanner Helland)
    t /= 100
    if t <= 66:
        r = 255
        g = 99.47 * math.log(t) - 161.12
        b = 0 if t <= 19 else 138.52 * math.log(t - 10) - 305.04
    else:
        r = 329.7 * (t - 60) ** -0.1332
        g = 288.12 * (t - 60) ** -0.0755
        b = 255
    c = [max(0, min(255, v)) / 255 for v in (r, g, b)]
    # Désaturé : à l'œil nu les couleurs des étoiles sont pâles
    return [0.55 * x + 0.45 for x in c]


def main(src, out, deep=False):
    stars = json.load(open(f"{src}/stars.{8 if deep else 6}.json"))["features"]
    rows = []
    for f in stars:
        ra, dec = f["geometry"]["coordinates"]
        mag = f["properties"]["mag"]
        try:
            bv = float(f["properties"].get("bv") or 0.6)
        except ValueError:
            bv = 0.6
        x, y, z = vec(ra, dec)
        r, g, b = bv_to_rgb(bv)
        # Éclat : les plus brillantes plus grosses et plus intenses (magnitude -1,5 à 6)
        size = max(1.2, min(7.0, 5.6 - 0.72 * mag))
        alpha = max(0.10 if deep else 0.18, min(1.0, 1.1 - 0.14 * mag))
        rows.append((x, y, z, r, g, b, alpha, mag if deep else size))
    rows.sort(key=lambda s: s[7] if deep else -s[7])
    with open(f"{out}/etoiles.bin", "wb") as o:
        o.write(struct.pack(">i", len(rows)))
        for s in rows:
            o.write(struct.pack(">8f", *s))

    # Constellations regroupées : pour chacune, ses segments, la direction de son nom et son nom français
    names = {f["id"]: f["properties"] for f in json.load(open(f"{src}/constellations.json"))["features"]}
    groups = []
    for f in json.load(open(f"{src}/constellations.lines.json"))["features"]:
        segs = []
        for line in f["geometry"]["coordinates"]:
            for a, b in zip(line, line[1:]):
                segs.append(vec(*a) + vec(*b))
        p = names.get(f["id"], {})
        disp = p.get("display", [0, 0])
        groups.append((p.get("fr") or p.get("name") or f["id"], vec(disp[0], disp[1]), segs))
    total = sum(len(g[2]) for g in groups)
    with open(f"{out}/constellations.bin", "wb") as o:
        o.write(struct.pack(">ii", len(groups), total))
        start = 0
        for name, c, segs in groups:
            b = name.encode("utf-8")
            o.write(struct.pack(">ii3fH", start, len(segs), *c, len(b)))
            o.write(b)
            start += len(segs)
        for name, c, segs in groups:
            for sg in segs:
                o.write(struct.pack(">6f", *sg))
    segs = [0] * total
    print(len(rows), "étoiles,", len(segs), "segments,", len(names), "constellations")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], len(sys.argv) > 3)
