# Fabrication des modèles d'AnatoGVR

Scripts lancés dans cet ordre (Python 3, numpy, scipy, trimesh, DracoPy, fast_simplification, moderngl ;
chemins à adapter en tête de fichier) :

1. `etape1.py` : lecture des sources glTF (Z-Anatomy, Human Reference Atlas) ;
2. `etape2.py 0.5 e` : simplification, avec un écart maximal d'un demi-millimètre ;
3. `zones.py` : tendons, cartilages, substance blanche ;
4. `etape3.py` : adaptation du modèle masculin au corps féminin, repères pris sur les os réels ;
5. `peau_h.py` : recalage de la peau masculine ;
6. `textes1.py`, `textes2.py`, `textes3.py`, `textes5.py`, `textes4.py` : noms et descriptions ;
7. `etape4.py` : assemblage, strates musculaires, écriture de `homme.ana` et `femme.ana`
   (à lancer avant `textes4.py`, qui lit la liste des structures).
