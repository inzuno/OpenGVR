# OpenGVR — lanceur VR libre pour Samsung Gear VR

OpenGVR redonne vie au **Samsung Gear VR** sans le logiciel Oculus/Meta (abandonné) : un lanceur en réalité
virtuelle, piloté avec la **manette Gear VR**, le **pavé du casque** ou le regard, qui affiche :

- les **jeux de vos PC** appairés dans [MoonlightGVR](https://github.com/inzuno/moonlightGVR), avec leurs jaquettes ;
  un clic lance directement le stream dans le casque ;
- les **vidéos et photos** du téléphone (360°, 180°, 3D côte à côte ou haut/bas, films sur écran de cinéma),
  classées par dossier ; les fichiers de la caméra **Samsung Gear 360** sont reconnus automatiquement ;
  « Ouvrir avec > Voir dans le casque (OpenGVR) » fonctionne aussi depuis la Galerie ;
- la **réalité augmentée** : l'image de la caméra arrière du téléphone devant les yeux, pour voir autour de
  soi sans enlever le casque (caméra + menu, ou caméra seule) ;
- les **applications Cardboard** installées ;
- les outils de **réglage optique** (mire) et de **diagnostic** de la manette. Le réglage optique fait dans
  OpenGVR vaut aussi pour MoonlightGVR.

Le dépôt contient aussi plusieurs applications VR, chacune avec sa tuile dans OpenGVR :

- **PhotoGVR** : appareil photo et caméra dans le casque (photo 4:3 ou 16:9, vidéo jusqu'en 4K, panorama
  en tournant la tête, flash, minuteur, objectifs grand-angle / principal / téléobjectif selon le téléphone) ;
- **WebGVR** : navigateur internet (moteur de Firefox, GeckoView) sur un grand écran virtuel : favoris,
  clavier virtuel, version ordinateur ou mobile, vidéos en plein écran, réalité augmentée en fond ;
- **BlasterGVR** : jeu de tir dans l'espace, de Mercure à Neptune. Chaque planète a son danger (éruptions
  solaires, brouillard acide, station à protéger, météorites, orages, débris de glace, drones camouflés,
  vents) et son vaisseau lourd ; armes à ramasser (mitraillette, pompe, double pistolet, bazooka), bouclier,
  tir chargé, radar et frappe de missiles au pad de la manette ; les ennemis hors champ sont signalés par
  une lueur rouge sur le bord, un son placé dans l'espace et la voix robot de l'assistant ;
- **ExoGVR** : jeu de tir en réalité augmentée ou virtuelle. Vous êtes dans une combinaison blindée : au
  centre, une vitre (la caméra du téléphone, au plus grand angle, ou un décor virtuel) ; à gauche et à
  droite, deux écrans dessinent les ennemis hors champ, du bord de la vitre jusque dans le dos. Robots
  masculins et féminins qui se démontent pièce par pièce, 16 missions avec défis, 4 chefs, survie, défi du
  jour, entraînement, 6 armes à améliorer, Gantelet qui attrape et renvoie les tirs, ralenti,
  micro-missiles, esquive en penchant la tête, son spatial, musique qui suit le combat ;
- **AnatoGVR** : le corps humain, homme et femme, couche par couche : peau, muscles superficiels, moyens
  et profonds, vaisseaux et nerfs, organes, squelette. Environ 2 900 structures par corps, chacune avec sa
  fiche en français, son nom latin et un lien Wikipédia ; recherche, coupes, systèmes à afficher ou masquer,
  structure isolée, une page d'explication par système. Sur l'écran du téléphone ou grandeur nature dans le
  casque. **Extension animaux, le chat** : environ 1 770 structures, 29 races avec leur pelage, leurs
  proportions et leur fiche (morphologie, caractère, santé), agrandi ou à sa taille réelle dans le
  casque. **Le chien** : os, muscles, peau et yeux d'un vrai modèle de chien, organes, vaisseaux et nerfs
  adaptés du chat ou schématiques ; environ 1 240 structures, 40 races avec robe, oreilles, queue et fiche ;
- **StarGVR** : astronomie. Le ciel en temps réel là où vous êtes (heure et position du téléphone, nord
  donné par la boussole et réglable) : étoiles, constellations, Soleil, Lune et planètes calculés, en VR
  totale (sol, horizon, points cardinaux) ou sur l'image de la caméra, avec ou sans superposition. Visez une
  constellation, une étoile ou une planète pour voir son nom et sa fiche, puis partez en voyage jusqu'à elle
  (planètes, étoiles, trou noir du centre de la galaxie, repris de BlasterGVR). Recherche vocale d'un astre
  (un chevron guide le regard jusqu'à lui) et visite guidée des plus beaux objets visibles, avec des conseils
  d'observation au télescope et la page Wikipédia ;
- **StarAR** : StarGVR sans casque, sur l'écran du téléphone tenu vers le ciel (caméra ou ciel seul) :
  toucher un astre pour sa fiche, pincer pour zoomer, mêmes recherche vocale, visite guidée et voyage.
  « Mon matériel » : boîtiers, objectifs, télescopes et oculaires enregistrés, champ couvert dessiné à l'échelle
  dans le ciel (rectangle pour une photo, cercle pour un oculaire) et aperçu du cadrage sur chaque astre. En vue
  « ciel seul », un doigt fait défiler le ciel ; le bouton aux flèches circulaires rend le suivi du téléphone.
- **BinoclAR** : on pointe le téléphone vers l'horizon et le paysage est nommé : sommets, cols, villages, lacs, rivières,
  cascades, sentiers de randonnée, sites d'escalade, châteaux, phares… avec altitude et distance, et un filtre par type. Seul ce qui est vraiment visible est affiché (calcul du relief jusqu'à
  255 km, courbure de la Terre comprise), avec les lignes de crête. Zoom au pincement, recherche, guidage, relief en 3D,
  zones gardées pour servir sans réseau. **Recalage** : le lieu visé se fige à l'écran, on amène le vrai lieu dessous,
  on valide ; cap et hauteur sont corrigés. **Photos** : le JPEG garde l'orientation, les lieux et les crêtes ; on
  les affiche, masque ou recale plus tard, sans réseau ;
- **BinoGVR** : la même chose dans le casque, avec des jumelles (gâchette tenue, ou glisser vers le haut).
- **AnatoM** : AnatoGVR sans casque, sur l'écran du téléphone : le corps humain, le chat et le chien couche par couche.

À venir : vidéos depuis le NAS, traductions (anglais, italien, espagnol, allemand).

Testé sur Galaxy S9 (SM-G960F, Android 10) et Galaxy S24+ (Android 17), sans root. Sur les téléphones
sans service Gear VR (S10 et plus récents), le pavé du casque n'est pas utilisable : prévoir la manette.

## Contenu du dépôt

- `gvrcore/` : bibliothèque VR commune (aussi utilisée par MoonlightGVR, en sous-module git) :
  rendu stéréoscopique avec correction des lentilles Gear VR, suivi de la tête, pilote Bluetooth LE de la
  manette Gear VR, pavé du casque, écran de cinéma virtuel, mire de réglage, diagnostic.
- `launcher/` : l'application OpenGVR.
- `photo/` : PhotoGVR.
- `web/` : WebGVR.
- `blaster/` : BlasterGVR.
- `exo/` : ExoGVR (modèles, décors, sons et musique entièrement calculés par le code).
- `tv/` : OpenGVR TV, à installer sur une télé ou un boîtier Google TV : affiche l'image du casque reçue par le réseau
  local (un œil, sans la déformation des lentilles). Envoi : `gvrcore/.../core/tv/TvLink.java`, activé pour toutes les applis dans le lanceur (Configuration) ;
- `anatom/` : AnatoM, AnatoGVR sur l'écran du téléphone, sans casque ni autorisation (reprend le code et les données de `anato/`).
- `anato/` : AnatoGVR. Les modèles et les textes (`anato/src/main/assets/`) sont sous licence CC BY-SA 4.0,
  voir `LICENCE.txt` dans ce dossier ; `tools/anatomie/` contient les scripts qui les fabriquent.
- `star/` : StarGVR.
- `starar/` : StarAR (reprend le code et les données de `star/`).
- `bino/` : BinoGVR, et tout le calcul du paysage (relief, visibilité, lieux, recalage, photos).
- `binoar/` : BinoclAR, anciennement BinoAR (reprend le code de `bino/`). Données : © contributeurs OpenStreetMap (ODbL), IGN (Licence
  Ouverte), Mapzen Terrain Tiles.

## Préparer le téléphone

Voir la section « Préparer le téléphone » de
[MoonlightGVR](https://github.com/inzuno/moonlightGVR/blob/gearvr/README_GEARVR.md) : il faut empêcher le
service Samsung Gear VR de lancer l'interface Oculus quand on branche le casque (appli Oculus installée, mode développeur Gear VR activé, Mirroring mode désactivé).

## Utilisation

1. Installer MoonlightGVR puis OpenGVR (les deux APK doivent être signés avec la même clé, c'est le cas des
   releases) et préparer le téléphone (voir ci-dessus).
2. Dans MoonlightGVR, hors du casque : appairer le PC et ouvrir une fois sa liste de jeux.
3. Ouvrir OpenGVR, **mettre le casque**, puis choisir les tuiles dans le casque.

Tout s'utilise **avec ou sans manette** : sans manette, on vise au regard (point au centre de la vue).

| Manette | Casque | Action |
|---|---|---|
| Viser une tuile | Regarder une tuile | la sélectionner |
| Gâchette ou clic du pavé | Tape sur le pavé | ouvrir |
| Retour | Retour | page précédente (appui long : quitter) |
| Glisser ←/→ | Glisser avant/arrière | page suivante / précédente |
| Home | Home, ou appui long sur le pavé | recentrer |
| Home (appui long) | Home (appui long) | réalité augmentée : désactivée → caméra + menu → caméra seule |

Dans le lecteur : gâchette ou tape = lecture/pause ; glisser avant/arrière = ±10 s ; glisser haut/bas =
changer de format (si la détection automatique se trompe) ; Retour = quitter.

**Mode test** (tuile Configuration de l'accueil) : consignes avec compte à rebours dans le casque, enregistrement de tous les
événements du casque et de la manette (fichiers `files/tests/` de l'application), mesure de la dérive de la
manette. Utile pour signaler un problème.

**Organiser l'accueil** : Configuration > **Ajout et réorganisation** : ajouter une appli, déplacer une tuile
(avancer / reculer), créer des dossiers et y ranger des tuiles, masquer des tuiles (récupérables dans « Tuiles
masquées »).

**PhotoGVR** (application séparée, même dépôt, module `photo`) : appareil photo et caméra dans le casque, avec
écran d'aperçu réglable, raccourcis sous l'aperçu (photo / vidéo / panorama, flash, zoom), paramètres (résolution,
qualité vidéo, minuteur, grille, stabilisation). Fichiers dans `DCIM/PhotoGVR`.

**Applis du téléphone** (NewPipe, YouTube…) : Configuration > Ajout et réorganisation > Ajouter une appli ; elles s'affichent dans l'écran
virtuel Samsung. Pour les piloter avec la manette, activer le service d'accessibilité « OpenGVR : manette Gear VR
dans les applis » (Paramètres > Accessibilité > Services installés).

Réalité augmentée : la caméra arrière doit être dégagée (retirer le cache avant du casque si besoin).

## Compilation

JDK 17+ (avec javac) et SDK Android (plateforme 37) :

```
./gradlew :launcher:assembleDebug
```

## Licence

GPL v3.
