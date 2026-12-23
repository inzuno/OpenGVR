# Définitions sans page française : traduction de l'extrait anglais (Wikipédia, CC BY-SA) par le modèle local.
import json, urllib.request, re, os
S = '/home/inzuno/dev/anatomie-src'; o = json.load(open(S + '/build/noms.json')); P = S + '/build/trad.json'; done = json.load(open(P)) if os.path.exists(P) else {}
for n, x in o.items():
    if x['page'] or not x['defen'] or n in done: continue
    d = re.sub(r'===?[^=]*===?', ' ', x['defen']); d = re.sub(r'\s+', ' ', d)[:700]
    p = ("Tu es anatomiste. Traduis ce texte en français, en deux ou trois phrases complètes, avec le vocabulaire anatomique officiel (TA2). N'ajoute aucune information absente du texte, supprime une phrase coupée à la fin. "
         f"Réponds uniquement par la traduction.\n\nStructure : {x['fr'] or n} ({n})\nTexte : {d}")
    r = json.load(urllib.request.urlopen(urllib.request.Request('http://localhost:11434/api/generate', json.dumps(dict(model='qwen4-64k', think=False, stream=False, prompt=p, options=dict(num_ctx=65536, temperature=.1))).encode()), timeout=120))
    done[n] = r['response'].strip()
    if len(done) % 20 == 0: json.dump(done, open(P, 'w'), ensure_ascii=False, indent=0)
json.dump(done, open(P, 'w'), ensure_ascii=False, indent=0); print('fini', len(done))
