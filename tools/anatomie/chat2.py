# Trie les maillages du chat : garde les vraies structures (pas les étiquettes ni les traits), noms français et latins, repère de l'application.
import pickle, re, os, sys, numpy as np
S = os.path.expanduser('~/dev/anatomie-src')
def noms():
    N = {}
    for r in open(S + '/chat/Resources/cat_navid.txt', encoding='utf-8-sig').read().splitlines()[1:]:
        a = r.split(';'); N[a[0]] = a[1].strip()
    return N
def charge():
    N = noms(); out = []
    for g, path, typ, mats, V, F, mi in pickle.load(open(S + '/build/chat_brut.pkl', 'rb')):
        if typ != 'MESH' or len(F) < 20: continue
        m = re.match(r'(\d+)(?:\*(\d+))?(.*)$', path[-1]); i, k, suf = m[1], m[2], m[3]
        if re.match(r'\.(i|j|s|t|[eo]\d*[lr])$', suf) or 'Text' in mats or g == 'Termes généraux': continue
        c = lambda q: (lambda z: N.get(z[1] + ('*' + z[2] if z[2] else '')) or N.get(z[1], '?'))(re.match(r'(\d+)(?:\*(\d+))?', q))
        side = 1 if '.l' in suf else 2 if '.r' in suf else 0
        P = np.stack([V[:, 0], V[:, 2], -V[:, 1]], 1).astype(float)
        out.append(dict(g=g, id=i + ('*' + k if k else ''), suf=suf, fr=c(path[-1]), par=[c(q) for q in path[:-1]], side=side, mats=mats, V=P, F=F.astype(np.int64), mi=mi))
    return out
if __name__ == '__main__':
    o = charge(); print(len(o), sum(len(x['F']) for x in o)); pickle.dump(o, open(S + '/build/chat_tri.pkl', 'wb'))
