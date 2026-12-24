# Vérifie les pages Wikipédia et assemble textes_chien.json, races_chien.json et la partie « chien » de systemes.json.
import re, json, sys, os, pickle, io, contextlib; S = os.path.expanduser('~/dev/anatomie-src'); sys.path.insert(0, S + '/outils')
with contextlib.redirect_stdout(io.StringIO()): import chat_textes3 as c3
from chat_textes1 import nf, cherche, D as DEF; import chat_textes2 as c2; from chien_textes1 import *
A = pickle.load(open(S + '/build/chien_c.pkl', 'rb')); T = json.load(open(S + '/build/textes_chat.json')); N = {}
for v in T.values(): N.setdefault(nf(v['f']), v)
base = lambda n: re.sub(r'\s*\[.*?\]', '', n)
PG = {'Crâne': 'Crâne', 'Truffe': 'Truffe (zoologie)', 'Muqueuse de la bouche et langue': 'Langue (anatomie)', 'Coussinets de la main': 'Coussinet plantaire', 'Coussinets du pied': 'Coussinet plantaire', 'Bulbe oculaire': 'Œil', 'Vibrisses': 'Vibrisse', 'Télencéphale': 'Télencéphale'}
FP = [(r'^Vertèbre caudale', 'Queue (anatomie)'), (r'^Phalange', 'Phalange (anatomie)'), (r'^(Incisive|Canine|Prémolaire|Molaire)', 'Dent'), (r'^Griffe', 'Griffe (anatomie)'), (r'^Os sésamoïde', 'Os sésamoïde'), (r'glutéal', 'Muscle fessier')]
c3.pages([p for _, _, p in SYS] + [r['w'] for r in RACES] + list(PG.values()) + [p for _, p in FP] + ['Chien', 'Dentition du chien', 'Brachycéphalie', 'Olfaction', 'Pelage du chien', 'Système nerveux', 'Appareil respiratoire', 'Squelette (anatomie)', 'Dent', 'Coussinet', 'Truffe', 'Chow-chow']); C = c3.C
O = {}; vide = []; cite = []
for x in A:
    i = x['id'][2:]; k = 'CHIEN:' + i
    if k in O: continue
    n = x['fr']; e = (T.get('CHAT:' + str(x.get('idc'))) if x.get('chat') else None) or N.get(nf(n)) or {}; b = base(n); m = 0; t = ''
    if FICHES.get(b): t, m = FICHES[b], 1
    else:
        for r_, q in FAMILLES:
            if re.search(r_, n): t, m = q, 1; break
    if not t: t = e.get('t') or cherche(n, DEF) or ''; m = e.get('m', 0)
    if not t: vide.append(n)
    if re.search(r'\bchats?\b', t) and not m == 1 and 'hien' not in t: cite.append(n)
    if re.search(r'\bchats?\b', t) and b not in FICHES: cite.append('!' + n) if 'hien' not in t else 0
    p = next((C.get(q) for r_, q in FP if re.search(r_, n)), None) or C.get(PG.get(b, '')) or e.get('w')
    if p == 'Vision du chat': p = 'Œil'
    d = dict(f=n, l=x.get('lat') or e.get('l'), t=t)
    if p: d['w'] = p.replace('_', ' ')
    if m: d['m'] = 1
    if i.startswith('T:'): d['s'] = 1
    elif x.get('chat') and not n.startswith('Griffe'): d['r'] = 1
    O[k] = d
print(len(O), 'fiches ; vides', vide); print('citent encore le chat', cite)
print('pages système', {p: C.get(p) for _, _, p in SYS}); print('races', {r['n']: C.get(r['w']) for r in RACES}); print({p: C.get(p) for p in list(PG.values()) + [q for _, q in FP] + ['Chien', 'Dentition du chien', 'Brachycéphalie', 'Olfaction', 'Pelage du chien', 'Coussinet', 'Truffe']})
a = os.path.expanduser('~/dev/opengvr/OpenGVR/anato/src/main/assets/'); W = lambda f, o: json.dump(o, open(a + f, 'w'), ensure_ascii=False, separators=(',', ':'))
REP = {'Robe du chien': 'Chien', 'Squelette du chien': 'Chien', 'Odorat du chien': 'Système nerveux', 'Syndrome brachycéphale': 'Appareil respiratoire'}
s = json.load(open(a + 'systemes.json')); s['chien'] = [dict(n=n, t=t, w=C.get(p) or C.get(REP.get(p, ''))) for n, t, p in SYS]; W('systemes.json', s)
W('textes_chien.json', O); W('races_chien.json', [dict(n=r['n'], w=C.get(r['w']), o=r['or_'], p=r['po'], a=r['an'], c=r['pe'], h=r['ca'], z=r['sa'], s=r['s']) for r in RACES])
import shutil; shutil.copy(S + '/build/chien.ana', a + 'chien.ana')
