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
   (à lancer avant `textes4.py`, qui lit la liste des structures) ;
8. `peau_f.py` puis `ecrire.py` : peau féminine resserrée sur les muscles (le relevé d'origine est celui
   d'une personne plus corpulente que le modèle musculaire).

## La peau, les visages et les cheveux

Source : MakeHuman et ses packs `makehuman_system_assets`, `hair01`, `skins01`, `skins02` (CC0), dans `mh/`.

1. `mh_pose.py` : pose le corps MakeHuman sur les articulations du squelette ;
2. `mh_ajuste.py` : l'ajuste à l'enveloppe des muscles, sans toucher au visage ;
3. `peau_ia.py vues`, `humains.py` (ComfyUI, `gen.py`), `peau_ia.py report` : grain de peau réaliste, reporté sur la texture ;
4. `peau_app.py` : écrit `homme.ana`, `femme.ana` et leurs textures.

## Le chat

Source : dossiers `Fbx chat`, `Definitions/Cat` et `Resources` du dépôt `Z-Anatomy/Unity-app_Z-Anatomy`.

1. `chat1.py` (Python avec le module `bpy`) : lecture des FBX ;
2. `chat2.py` : tri, noms, repère de l'application ;
3. `chat3.py` (avec `chat_peau.py`) : moitiés manquantes, zones, face extérieure de la peau, simplification ;
4. `chat4.py` : tracés schématiques des vaisseaux, nerfs, nœuds lymphatiques et glandes ;
5. `chat5.py` : strates musculaires, longueur du pelage, écriture de `chat.ana` (`-r` : écriture seule) ;
6. `chat_textes1.py`, `chat_textes3.py` : fiches, pages des systèmes, races (textes dans `chat_textes2.py`).
