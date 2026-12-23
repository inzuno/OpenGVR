# Noms latins et définitions françaises du chat (fichiers de Z-Anatomy). -> build/chat_noms.json
import json, os, re, pickle, unicodedata, glob, sys
S = os.path.expanduser('~/dev/anatomie-src'); sys.path.insert(0, S + '/outils')
from chat3 import propre
nf = lambda s: re.sub(r'[^a-z0-9]+', ' ', unicodedata.normalize('NFKD', s.lower().replace('œ', 'oe').replace('’', "'")).encode('ascii', 'ignore').decode()).strip()
LAT = {}
for r in open(S + '/chat/Resources/cat-translations.txt', encoding='utf-8-sig').read().splitlines()[1:]:
    a = r.split(';')
    if len(a) > 4 and a[4] and a[2]: LAT.setdefault(nf(a[4]), a[2].strip()); LAT.setdefault(nf(propre(a[4])), a[2].strip())
D = {}
for f in glob.glob(S + '/chat/Definitions/Cat/*.txt'):
    n = os.path.basename(f)[:-4]; t = open(f, encoding='utf-8', errors='replace').read().replace('﻿', ''); L = [q.strip() for q in t.splitlines()]
    while L and (not L[0] or L[0] == L[0].upper() and len(L[0]) > 2): L.pop(0)
    t = re.sub(r'\n{2,}', '\n', '\n'.join(L)).strip()
    if len(t) > 15: D.setdefault(nf(n), t); D.setdefault(nf(propre(n)), t)
def cherche(n, table):
    c = [n, re.sub(r'\s*\[.*?\]', '', n), re.sub(r'.*\[(.*?)\].*', r'\1', n), re.sub(r'\s*\(.*?\)', '', n), re.sub('s$', '', n), n + 's']
    c += [re.sub(r' du (premier|deuxième|troisième|quatrième|cinquième) (doigt|orteil).*', '', n), re.sub(r'^Glande', 'Ganglion', n), re.sub('^(Première|Deuxième|Troisième|Quatrième|Cinquième|Sixième|Septième|Huitième|Neuvième|Dixième|Onzième|Douzième|Treizième) (côte|sternèbre)', r'\2s', n), re.sub(r'^(Premier|Deuxième|Troisième|Quatrième|Cinquième) (méta\w+)', r'\2', n), re.sub(r'^Vertèbre ([CTL])\w+.*', lambda m: {'C': 'Vertèbres cervicales', 'T': 'Vertèbres thoraciques', 'L': 'Vertèbres lombales'}[m[1]], n), re.sub(r'^Vertèbre Cc\d+', 'Vertèbres caudales', n)]
    for q in c:
        for v in (nf(q), nf('les ' + q)):
            if v in table: return table[v]
if __name__ == '__main__':
    A = pickle.load(open(S + '/build/chat_b.pkl', 'rb')); R = {}
    for x in A:
        k = 'CHAT:' + x['id']
        if k in R: continue
        R[k] = dict(f=x['fr'], l=x.get('lat') or cherche(x['fr'], LAT), t=cherche(x['fr'], D) or '', s=int(bool(x.get('tr'))), sys=x['sys'], par=[p for p in x['par'][-2:]])
    m = [v['f'] for v in R.values() if not v['t']]; print(len(R), 'sans texte', len(m), 'sans latin', sum(not v['l'] for v in R.values()), 'longueur moyenne', sum(len(v['t']) for v in R.values()) / len(R)); print(m)
    json.dump(R, open(S + '/build/chat_noms.json', 'w'), ensure_ascii=False, indent=0)
    for q in ('Humérus', 'Clavicule', 'Muscle grand dorsal', 'Griffe du deuxième orteil', 'Rein', 'Estomac [Gaster]', 'Artère fémorale', 'Vertèbre C3', 'Région costale'):
        v = next(v for v in R.values() if v['f'] == q); print('##', q, v['l'], len(v['t']), v['t'][:500])
