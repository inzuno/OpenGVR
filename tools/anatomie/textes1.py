# Associe chaque structure Z-Anatomy à un nom français (TA2) et à une page Wikipédia française.
import json, re, csv, pickle, urllib.parse, urllib.request, time, os
S = '/home/inzuno/dev/anatomie-src'
z = pickle.load(open(S + '/build/z_e.pkl', 'rb')); base = lambda n: re.sub(r'\.(l|r)$', '', n).strip()
names = sorted({base(x[1]) for x in z})
ta = {}
for l in open(S + '/TA2.csv', encoding='utf-8-sig'):
    p = l.strip().strip('"').split(';')
    if len(p) > 4: ta.setdefault(p[1].lower().strip(), (p[0], p[3].strip(' .@'), p[2]))
defs = json.load(open(S + '/nq/definitions.json'))
wd = {}
for r in csv.DictReader(open(S + '/wd_ta2.csv')): 
    k = re.sub(r'\D', '', r['id'])
    if k and (k not in wd or r['fr']): wd[k] = r
entit = {}
for f in ('wd_ta2', 'wd_fma', 'wd_ub'):
    for r in csv.DictReader(open(f'{S}/{f}.csv')):
        if r['en'] and r['fr']: entit[urllib.parse.unquote(r['en'].split('/wiki/')[1])] = urllib.parse.unquote(r['fr'].split('/wiki/')[1])
def clean(n):
    n = n.strip("' "); n = re.sub(r'^\((.*)\)$', r'\1', n); n = re.sub(r'\*|\((?=[^)]*$)', '', n); return re.sub(r'\s+', ' ', n).strip()
def find(n):
    for q in (n, clean(n), re.sub(r'\s*\([^)]*\)', '', clean(n)), clean(n) + ' muscle', re.sub(' muscle$', '', clean(n)), re.sub(r'^Vertebra ([CTL])(\d+)$', '', n)):
        if q.lower() in ta: return ta[q.lower()]
out = {}; en = {}
for n in names:
    t = find(n); d = defs.get(n) or defs.get(clean(n)); m = re.search(r'https?://en\.wikipedia\.org/wiki/(\S+)', d or '')
    e = urllib.parse.unquote(m.group(1)).split('#')[0].rstrip('.,;)') if m else None
    fr = None
    if t and t[0] in wd and wd[t[0]]['fr']: fr = urllib.parse.unquote(wd[t[0]]['fr'].split('/wiki/')[1])
    if not fr and e: fr = entit.get(e)
    out[n] = dict(ta=t[0] if t else None, fr=t[1] if t else None, la=t[2] if t else None, page=fr, en=e, defen=re.sub(r'\s*https?://\S+', '', d) if d else None)
    if e and not fr: en[e] = 1
# Liens interlangues pour les autres
def api(host, **q):
    q.update(format='json', formatversion=2); u = f'https://{host}.wikipedia.org/w/api.php?' + urllib.parse.urlencode(q)
    for k in range(4):
        try: return json.load(urllib.request.urlopen(urllib.request.Request(u, headers={'User-Agent': 'anatomy-atlas-builder/0.1'}), timeout=40))
        except Exception as ex: time.sleep(3 * (k + 1))
    return {}
if __name__ == '__main__':
    L = sorted(en); ll = {}
    for i in range(0, len(L), 50):
        c = {}; 
        while True:
            r = api('en', action='query', prop='langlinks', titles='|'.join(L[i:i + 50]), lllang='fr', lllimit=500, redirects=1, **c); q = r.get('query', {})
            back = {}
            for k in q.get('normalized', []) + q.get('redirects', []): back.setdefault(k['to'], []).append(k['from'])
            for p in q.get('pages', []):
                if p.get('langlinks'):
                    st = [p['title']]
                    while st:
                        a = st.pop(); ll[a.replace(' ', '_')] = p['langlinks'][0]['title']; st += back.get(a, [])
            if 'continue' in r: c = r['continue']
            else: break
        time.sleep(.3)
    for n, o in out.items():
        if not o['page'] and o['en']: o['page'] = ll.get(o['en'].replace(' ', '_'))
    json.dump(out, open(S + '/build/noms.json', 'w'), ensure_ascii=False, indent=0)
    print(len(out), 'avec nom fr', sum(1 for o in out.values() if o['fr']), 'avec page', sum(1 for o in out.values() if o['page']), 'def en', sum(1 for o in out.values() if o['defen']))
    print([n for n, o in out.items() if not o['fr']])
