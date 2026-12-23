# Relecture des traductions par le modèle local : orthographe et mots restés en anglais seulement.
import json, urllib.request, re, os
S = '/home/inzuno/dev/anatomie-src'; T = json.load(open(S + '/build/trad.json')); P = S + '/build/trad2.json'; D = json.load(open(P)) if os.path.exists(P) else {}
for k, t in T.items():
    if k in D or 'halanx' in k: continue
    if 'Texte' in t[:300]: t = re.sub(r'^.*?\bTexte\s*:\s*', '', t, flags=re.S)
    t = re.sub(r'^Structure\s*:[^\n]*\n', '', t); t = re.sub(r'^Structure\s*:\s*[^.]*\.\s*', '', t).replace('*', ''); t = re.sub(r'\s+', ' ', t).strip()
    p = "Relis ce texte d'anatomie en français. Corrige l'orthographe, la grammaire, les accords et remplace les mots restés en anglais. Ne change pas le sens, n'ajoute rien, ne commente pas. Réponds uniquement par le texte corrigé.\n\n" + t
    r = json.load(urllib.request.urlopen(urllib.request.Request('http://localhost:11434/api/generate', json.dumps(dict(model='qwen4-64k', think=False, stream=False, prompt=p, options=dict(num_ctx=65536, temperature=0))).encode()), timeout=120))['response'].strip()
    D[k] = r if .6 < len(r) / max(1, len(t)) < 1.5 else t
    if len(D) % 20 == 0: json.dump(D, open(P, 'w'), ensure_ascii=False, indent=0)
json.dump(D, open(P, 'w'), ensure_ascii=False, indent=0); print('fini', len(D))
