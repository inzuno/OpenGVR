# Introductions des pages Wikipédia françaises.
import json, sys, time, re; sys.path.insert(0, '/home/inzuno/dev/anatomie-src/outils')
from hra_noms import N; import importlib.util as iu
s = iu.spec_from_file_location('t1', '/home/inzuno/dev/anatomie-src/outils/textes1.py'); t1 = iu.module_from_spec(s); s.loader.exec_module(t1); api, S = t1.api, t1.S
o = json.load(open(S + '/build/noms.json')); T = sorted({x['page'].replace('_', ' ') for x in o.values() if x['page']} | {v[1] for v in N.values() if v} | {b for _, b, _ in __import__('repli').P})
import os; P = S + '/build/wiki_fr.json'; old = json.load(open(P)) if os.path.exists(P) else {}; TT = T; T = [t for t in T if not (old.get(t) or [0, 0])[1]]; print('à chercher', len(T), flush=True)
ex = {}; al = {}
for i in range(0, len(T), 10):
    c = {}
    while True:
        r = api('fr', action='query', prop='extracts|pageprops', ppprop='disambiguation', exintro=1, explaintext=1, exlimit=20, titles='|'.join(T[i:i + 10]), redirects=1, **c); q = r.get('query', {})
        for k in q.get('normalized', []) + q.get('redirects', []): al[k['from']] = k['to']
        for p in q.get('pages', []):
            if p.get('missing'): ex.setdefault(p['title'], None)
            elif p.get('extract'): ex[p['title']] = None if 'disambiguation' in p.get('pageprops', {}) else p['extract']
        if 'continue' in r: c = r['continue']
        else: break
    time.sleep(1); print(i, flush=True)
def res(t):
    for _ in range(4):
        if t in al: t = al[t]
    return t
T = TT; out = {t: tuple(old[t]) if (old.get(t) or [0, 0])[1] else (res(t), ex.get(res(t))) for t in T}
json.dump(out, open(S + '/build/wiki_fr.json', 'w'), ensure_ascii=False, indent=0)
print(len(T), 'trouvées', sum(1 for v in out.values() if v[1])); print('manquantes', [t for t, v in out.items() if not v[1]]); print(list(out.items())[100:103])
