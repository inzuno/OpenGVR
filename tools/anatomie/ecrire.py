# Réécrit les fichiers de l'application à partir des corps déjà assemblés (build/corps.pkl).
import sys, pickle; S = '/home/inzuno/dev/anatomie-src'; sys.path.insert(0, S + '/outils'); import etape4
A = pickle.load(open(S + '/build/corps.pkl', 'rb'))
for s in 'fm': etape4.write(A[s], s, None, None)
