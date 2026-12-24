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
4. `cuisses.py` : redonne du volume aux muscles des cuisses, aplatis sur le côté (repart de ses sauvegardes) ;
5. `peau_app.py` : écrit `homme.ana`, `femme.ana` et leurs textures.

## Le chat

Source : dossiers `Fbx chat`, `Definitions/Cat` et `Resources` du dépôt `Z-Anatomy/Unity-app_Z-Anatomy`.

1. `chat1.py` (Python avec le module `bpy`) : lecture des FBX ;
2. `chat2.py` : tri, noms, repère de l'application ;
3. `chat3.py` (avec `chat_peau.py`) : moitiés manquantes, zones, face extérieure de la peau, simplification ;
4. `chat4.py` : tracés schématiques des vaisseaux, nerfs, nœuds lymphatiques et glandes ;
5. `chat5.py` : strates musculaires, longueur du pelage, écriture de `chat.ana` (`-r` : écriture seule) ;
6. `chat6.py` : intérieur des oreilles et relief du corps adoucis, réécrit `chat.ana` ;
7. `chat_textes1.py`, `chat_textes3.py` : fiches, pages des systèmes, races (textes dans `chat_textes2.py`).

## Comparer les races à des photos

`comparaison/` : `ref2.py` et `ref3.py` génèrent des vues de référence (ComfyUI, Qwen-Image-Edit), `g3d.py` en tire une forme 3D
(TRELLIS.2), `pl2.py` monte les planches appli / référence, `cale.py` ajuste pattes, carrure, cou et longueur des chiens.
Version de test de l'appli : `--ez nu true --es planche tout` photographie chaque race sous sept angles.
Les images générées servent de guide seulement : elles se trompent sur certaines races et ne sont pas dans l'appli.

## Le chien

Source : `dm_control/suite/dog_assets` du dépôt `google-deepmind/dm_control` (Apache 2.0), dans `chien/src/`.
Le chat doit avoir été fabriqué avant.

1. `chien1.py` : lecture des maillages, noms français et latins, repère de l'application ;
2. `chien2.py` : organes, vaisseaux, nerfs et ligaments du chat reportés sur le chien (déformation guidée par les os communs) ;
3. `chien3.py` : peau en régions, yeux, gueule, truffe, griffes, strates musculaires, pelage, écriture de `chien.ana` ;
4. `chien_textes2.py` : fiches, pages des systèmes, races (textes dans `chien_textes1.py`), copie dans l'application.
