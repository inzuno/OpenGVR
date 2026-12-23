# Vérifie les pages Wikipédia, assemble textes_chat.json, systemes.json et races.json.
import json, os, re, sys, time, urllib.request, urllib.parse
S = os.path.expanduser('~/dev/anatomie-src'); sys.path.insert(0, S + '/outils')
from chat_textes2 import *
CF = S + '/build/wiki_chat.json'; C = json.load(open(CF)) if os.path.exists(CF) else {}
def pages(T):
    T = [t for t in dict.fromkeys(T) if t not in C]
    for i in range(0, len(T), 40):
        b = T[i:i + 40]; u = 'https://fr.wikipedia.org/w/api.php?' + urllib.parse.urlencode(dict(action='query', format='json', formatversion=2, redirects=1, prop='pageprops', ppprop='disambiguation', titles='|'.join(b)))
        for k in range(5):
            try: j = json.load(urllib.request.urlopen(urllib.request.Request(u, headers={'User-Agent': 'anatomy-atlas-builder/0.1'}), timeout=40)); break
            except Exception as e: time.sleep(4 * (k + 1))
        q = j['query']; m = {x['from']: x['to'] for x in q.get('normalized', [])}; r = {x['from']: x for x in q.get('redirects', [])}; ok = {p['title']: not p.get('missing') and 'disambiguation' not in p.get('pageprops', {}) for p in q['pages']}
        for t in b:
            n = m.get(t, t); frag = False
            for _ in range(3):
                if n in r: frag |= 'tofragment' in r[n]; n = r[n]['to']
            C[t] = n if ok.get(n) else None
        time.sleep(1); json.dump(C, open(CF, 'w'), ensure_ascii=False)
R = json.load(open(S + '/build/chat_noms.json')); V = {}
for k, e in R.items():
    n = e['f']; b = re.sub(r'\s*\[.*?\]|\s*\(.*?\)', '', n); v = [b, re.sub(r'.*\[(.*?)\].*', r'\1', n), re.sub(r'^(Os|Muscle|Partie \w+ d\w+) ', '', b).capitalize()]
    v += [re.sub(r"^(Première|Deuxième|Troisième|Quatrième|Cinquième|Sixième|Septième|Huitième|Neuvième|Dixième|Onzième|Douzième|Treizième) côte$", 'Côte (anatomie)', b)]
    if b.startswith('Vertèbre C'): v.append('Vertèbre cervicale')
    if b.startswith('Vertèbre T'): v.append('Vertèbre thoracique')
    if b.startswith('Vertèbre L'): v.append('Vertèbre lombaire')
    v += {'Griffe': ['Griffe'], 'Coussinet': ['Coussinet (anatomie)', 'Coussinet plantaire'], 'Vibrisses': ['Vibrisse'], 'Poils tactiles': ['Vibrisse']}.get(next((q for q in ('Griffe', 'Coussinet', 'Vibrisses', 'Poils tactiles') if b.startswith(q)), ''), [])
    v += {'Rein': ['Rein'], 'Utérus': ['Utérus'], 'Thyroïde': ['Thyroïde'], 'Langue': ['Langue (anatomie)'], 'Nerf ischiatique': ['Nerf sciatique'], 'Bulbe oculaire': ['Vision du chat', 'Œil'], 'Vessie urinaire': ['Vessie'], 'Rate': ['Rate'], 'Clavicule': ['Clavicule']}.get(b, [])
    if b.startswith('Lobe') and 'poumon' in n: v.append('Poumon')
    if b.startswith('Lobe') and 'hépat' in n or b in ('Lobe carré', 'Lobe caudé'): v.append('Foie')
    if b.startswith('Nœud'): v.append('Nœud lymphatique')
    V[k] = [q for q in dict.fromkeys(v) if q and len(q) > 2]
pages([q for v in V.values() for q in v] + [p for _, _, p in S_CHAT + S_HUMAIN] + [r['w'].replace('_', ' ') for r in RACES])
T = {}; man = fam = nop = 0
BAN = re.compile(r'^(Orbite|Canine|Pharyngienne|Région .*|Palatin|Frontal|Rond|Carré|Droit|Long|Court|Grand .*|Latéral|Médial|Transverse|Nasal|Canin|Coude|Brachial|Radial|Partie.*|Commune?|Temporal|Occipital|Masséter$|Incisif|Vestibule|Arc .*|Cils|Tragi|Lyssa|Adducteur|Extenseur.*|Fléchisseur.*|Ligament$|Bourse$|Pharyngien|Chef.*)$')
for k, e in R.items():
    n = e['f']; b = re.sub(r'\s*\[.*?\]', '', n); t = e['t']; m = 0
    if FICHES.get(b): t = FICHES[b]; m = 1; man += 1
    elif not t:
        for r_, q in FAMILLES:
            if re.search(r_, n): t = q; fam += 1; break
        m = 1
    p = next((C[q] for q in V[k] if C.get(q) and not BAN.match(q)), None)
    if not p: nop += 1
    d = dict(f=n, l=e['l'], t=t)
    if p: d['w'] = p.replace('_', ' ')
    if m: d['m'] = 1
    if e['s']: d['s'] = 1
    T[k] = d
print(len(T), 'fiches', man, 'rédigées', fam, 'par famille', 'sans page', nop); print([x['f'] for x in T.values() if not x['t']])
used = {x['f'] for x in T.values()}; print('fiches non utilisées', [k for k in FICHES if FICHES[k] and k not in used and not any(re.sub(r'\s*\[.*?\]', '', u) == k for u in used)])
print('pages système', {p: C[p] for _, _, p in S_CHAT + S_HUMAIN if not C[p] or 1 and C[p] != p.replace('_', ' ')}); print('races', {r['n']: C[r['w'].replace('_', ' ')] for r in RACES})
import collections; print(collections.Counter(x.get('w') for x in T.values()).most_common(60))
A = S + '/build/'; json.dump(T, open(A + 'textes_chat.json', 'w'), ensure_ascii=False, separators=(',', ':'))
sy = lambda L: [dict(n=n, t=t, w=C[p]) for n, t, p in L]
json.dump(dict(chat=sy(S_CHAT), humain=sy(S_HUMAIN)), open(A + 'systemes.json', 'w'), ensure_ascii=False, separators=(',', ':'))
json.dump([dict(n=r['n'], w=C[r['w'].replace('_', ' ')], o=r['or_'], p=r['po'], a=r['an'], c=r['pe'], h=r['ca'], z=r['sa'], s=r['s']) for r in RACES], open(A + 'races.json', 'w'), ensure_ascii=False, separators=(',', ':'))
