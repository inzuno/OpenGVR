#!/usr/bin/env python3
"""Base de lieux livrée avec BinoclAR / BinoGVR (bino/src/main/assets/lieux.bin).
Entrée : réponses Overpass {boîte: [éléments]} ; données © contributeurs OpenStreetMap, ODbL.
Usage : make_bino_places.py base.json lieux.bin"""
import gzip, json, re, sys

def num(s, default):
    m = re.match(r'-?\d+(\.\d+)?', (s or '').strip().replace(',', '.'))
    return float(m.group()) if m else default

seen, out = set(), []
for elements in json.load(open(sys.argv[1])).values():
    for e in elements:
        k = (e['type'], e['id'])
        t = e.get('tags', {})
        c = e.get('center', e)
        name = re.sub(r'\s+', ' ', t.get('name:fr') or t.get('name') or '').strip()
        if k in seen or not name or 'lat' not in c:
            continue
        seen.add(k)
        nat, place, h = t.get('natural'), t.get('place'), 0
        if nat in ('peak', 'volcano'):
            kind, what = 0, 'sommet' if nat == 'peak' else 'volcan'
        elif t.get('man_made') == 'lighthouse':
            kind, what, h = 8, 'phare', num(t.get('height'), 25)
        elif place in ('city', 'town'):
            kind, what = 2, 'grande ville' if place == 'city' else 'ville'
        elif nat == 'water':
            kind, what = 3, 'lac'
        else:
            continue
        pop = int(num(re.sub(r'[ .,]', '', t.get('population', '')), 0))
        ele = num(t.get('ele'), None)
        wiki = re.sub(r'\s+', ' ', t.get('wikipedia') or t.get('wikidata') or '')
        out.append('\t'.join(map(str, (kind, what, name, round(c['lat'], 5), round(c['lon'], 5),
                                       'NaN' if ele is None else ele, h, pop, wiki))))
open(sys.argv[2], 'wb').write(gzip.compress(('\n'.join(out) + '\n').encode(), 9, mtime=0))
print(len(out), 'lieux')
