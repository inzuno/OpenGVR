# Fiches de l'application : nom français, latin, texte, page Wikipédia.
import json, re, struct, sys, csv; S = '/home/inzuno/dev/anatomie-src'; sys.path.insert(0, S + '/outils')
from hra_noms import N as HN, texte; from repli import repli
noms = json.load(open(S + '/build/noms.json')); trad = json.load(open(S + '/build/trad2.json')); W = json.load(open(S + '/build/wiki_fr.json'))
FR = {'Anterior occipital sulcus*': 'Sillon occipital antérieur', 'Anterior temporal branch': 'Branche temporale antérieure', 'Artery of central sulcus': 'Artère du sillon central', 'Artery of precentral sulcus': 'Artère du sillon précentral', 'Branch to angular gyrus': 'Branche du gyrus angulaire',
 'Cingulate gyrus and sulcus (Middle anterior part)': 'Gyrus et sillon cingulaires (partie moyenne antérieure)', 'Cingulate gyrus and sulcus (Middle posterior part)': 'Gyrus et sillon cingulaires (partie moyenne postérieure)', 'Cingulate gyrus and sulcus (Posterior dorsal part)': 'Gyrus et sillon cingulaires (partie postéro-dorsale)', 'Cingulate gyrus and sulcus (Anterior part)': 'Gyrus et sillon cingulaires (partie antérieure)',
 'Coracobrachial bursa': 'Bourse coracobrachiale', 'Cruciform part of fibrous sheath of digit of hand': 'Partie cruciforme de la gaine fibreuse des doigts', 'Distal lateral striate branches': 'Branches striées latérales distales', 'Proximal lateral striate branches': 'Branches striées latérales proximales', 'Inferior occipital gyrus and sulcus*': 'Gyrus et sillon occipitaux inférieurs',
 'Insular branches of middle cerebral artery (M2-segment)': "Branches insulaires de l'artère cérébrale moyenne (segment M2)", 'Lat_Fis-ant-Horizont': 'Sillon latéral, rameau antérieur horizontal', 'Lat_Fis-ant-Vertical': 'Sillon latéral, rameau ascendant', 'Lat_Fis-post': 'Sillon latéral, rameau postérieur', 'Lateral frontobasal artery': 'Artère frontobasale latérale', 'Lateral occipital gyrus (Middle occipital gyrus*)': 'Gyrus occipital latéral (moyen)',
 'Lunate sulcus': 'Sillon semi-lunaire', 'Middle cerebral artery (M3 segment)': 'Artère cérébrale moyenne (segment M3)', 'Middle genicular artery': 'Artère moyenne du genou', 'Node of arch of azygos vein': "Nœud de l'arc de la veine azygos", 'Node of ligamentum arteriosum': 'Nœud du ligament artériel', 'Paracentral gyrus and sulcus*': 'Lobule et sillon paracentraux',
 'Posterior lateral nasal branches of sphenopalatine artery.': "Branches nasales postérieures latérales de l'artère sphénopalatine", 'Posterior parietal artery': 'Artère pariétale postérieure', 'Posterior temporal branch': 'Branche temporale postérieure', 'Posterior transverse collateral sulcus': 'Sillon collatéral transverse postérieur', 'Prefrontal artery': 'Artère préfrontale', 'Subcutaneous acromial bursa': 'Bourse subcutanée acromiale', 'Subfacial prepatellar bursa': 'Bourse prépatellaire subfasciale',
 'Sulcus interm_prim-Jensen': 'Sillon intermédiaire primaire (de Jensen)', 'Temporo-occipital branch': 'Branche temporo-occipitale', 'Tendon sheath of extensors carpi radialis': 'Gaine des tendons extenseurs radiaux du carpe', 'Trochanteric bursa of gluteus medius muscle': 'Bourse trochantérique du muscle moyen glutéal', 'Third rib': 'Troisième côte', 'Capitate bone': 'Capitatum (grand os)', 'White matter of telencephalon': 'Substance blanche du cerveau'}
def nom(n, x):
    f = FR.get(n) or x['fr'] or n; f = re.sub(r'\s+', ' ', f.replace('onoeud', 'onœud').replace('oeil', 'œil').replace('Oeso', 'Œso').replace('oeso', 'œso').replace('/ ', ' ou ').replace('*', '')).strip(); f = f.replace('Lymphonœud', 'Nœud lymphatique').replace('Nœud lymphatiques', 'Nœuds lymphatiques'); return f[0].upper() + f[1:]
def coupe(t, m=900):
    t = re.sub(r'\s+', ' ', re.sub(r'\([^()]*(prononc|API|\[)[^()]*\)', '', t)).replace(' ,', ',').strip(); t = re.sub(r'\(\s*[;,]?\s*\)', '', t)
    if len(t) <= m: return t
    c = t[:m]; k = max(c.rfind('. '), c.rfind(' ; ')); return c[:k + 1] if k > 200 else c.rsplit(' ', 1)[0] + '…'
def tr(t):
    t = re.sub(r'^.*?\bTexte\s*:\s*', '', t, flags=re.S) if 'Texte' in t[:300] else t; return re.sub(r'\s+', ' ', re.sub(r'^Structure\s*:[^\n]*\n', '', t).replace('*', '')).strip()
used = set()
for f in ('homme', 'femme'):
    import gzip; b = gzip.open(f'{S}/build/{f}.ana').read(); n = struct.unpack('<I', b[4:8])[0]; used |= {x['e'] for x in json.loads(b[16:16 + n])}
out = {}; st = dict(page=0, trad=0, repli=0, vide=0)
for e in sorted(used):
    if e.startswith('HRA:'):
        v = HN[e[4:]]; d = W.get(v[1]) or [None, None]; proper = v[0].split(' (')[0].lower()[:6] == v[1].lower()[:6] and len(v[0].split()) <= len(v[1].split()) + 2
        own = texte(e[4:]); out[e] = dict(f=v[0], w=d[0] if d[1] else None, t=own or (coupe(d[1]) if d[1] else ''), p=0 if proper and not own else 1); st['page' if d[1] else 'vide'] += 1; continue
    x = noms[e]; r = dict(f=nom(e, x)); 
    if x['la']: r['l'] = x['la'].strip('() ')
    d = W.get((x['page'] or '').replace('_', ' ')) or [None, None]
    if d[1]: r.update(w=d[0], t=coupe(d[1])); st['page'] += 1
    else:
        b, c = repli(e); d2 = W.get(b or '') or [None, None]
        if e in trad and 'halanx' not in e and len(tr(trad[e])) > 15: r.update(t=coupe(tr(trad[e])), a=1); st['trad'] += 1
        elif c: r['t'] = c; st['repli'] += 1
        else: r['t'] = ''; st['vide'] += 1
        if d2[0] and d2[1]: r.update(w=d2[0], p=1)
        elif x['page'] and (W.get(x['page'].replace('_', ' ')) or [0])[0]: r['w'] = x['page'].replace('_', ' ')
    out[e] = r
json.dump(out, open(S + '/build/textes.json', 'w'), ensure_ascii=False, separators=(',', ':')); print(len(out), st, 'sans page', sum(1 for r in out.values() if not r.get('w')), len(json.dumps(out)))
print([k for k, r in out.items() if not r['t']]); import random; random.seed(5); [print(k, json.dumps(out[k], ensure_ascii=False)[:420]) for k in random.sample(list(out), 16)]
