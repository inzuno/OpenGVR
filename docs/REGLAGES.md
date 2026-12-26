# Réglages d'OpenGVR — arborescence actuelle (20/12/2026)

Légende : **[partagé]** = vaut pour toutes les applis (lu dans le lanceur OpenGVR, qui fait
référence) · **[local]** = propre à chaque appli · *(caché)* = existe mais sans écran pour le régler.

## 1. Lanceur OpenGVR — en-tête de l'accueil
- **Luminosité − / +** : luminosité du téléphone par pas de 10 % (coupe la luminosité auto).
- **AR Mode** : off → on (caméra + menu) → seule (caméra sans menu), et pour chaque mode chaque
  objectif du téléphone (0,6× / 1× / 3× sur S24+). [local lanceur]
- **Quitter** (en bas à droite de l'accueil) : ferme OpenGVR ; l'appui long sur Retour le fait aussi.
- **État** (affichage seul) : batterie, son (volume médias + mode sonnerie/vibreur/silencieux),
  BT (gris coupé, blanc activé, bleu connecté), Wi-Fi, réseau mobile.

## 2. Lanceur — tuile Configuration
- **Fond du menu** : opaque / transparent (pour voir la réalité augmentée derrière). [local]
- **Défilement des pages** : horizontal (par défaut) ou vertical ; seul cet axe change de page. [local]
- **Manette hors d'OpenGVR** : déconnectée en quittant OpenGVR (par défaut), ou gardée pour piloter les applis 2D dans le casque (service d'accessibilité). [local]
- **Ajout et réorganisation**
  - ➕ Ajouter une appli : choisir une appli installée (applis normales ou Cardboard).
  - 📁 Nouveau dossier.
  - 👁 Tuiles masquées : les réafficher.
  - Toucher une tuile → ◀ Avancer / Reculer ▶ · Ranger dans un dossier · Sortir du dossier · Masquer.
  - Toucher un dossier → Organiser le contenu · Changer le nom (liste de noms) · Supprimer le dossier.
- **Réglage optique** (mire dans le casque ; glisser gauche/droite = choisir, haut/bas = modifier)
  1. Distorsion (force de la correction des lentilles) [partagé]
  2. Écart des lentilles (mm) [partagé]
  3. Décalage vertical (mm) [partagé]
  4. Taille de l'écran (m) [local]
  5. Distance de l'écran (m) [local]
  6. Écran incurvé [local]
  7. Aberration chromatique [partagé]
  8. Dérive de la manette (°/s) [partagé]
  9. Calibration de la manette (s retournée, ou désactivée) [partagé]
  10. Format de la réalité augmentée (16:9 / 4:3) [partagé]
  11. Rotation de la caméra (RA) (0/90/180/270°) [partagé]
- **Manette** (correction de dérive) [partagé]
  - Correction au repos : activée / désactivée.
  - Calibration retournée : désactivée / 3 / 5 / 8 / 12 s.
  - Dérive manuelle (touchez = remise à 0) · Dérive − 0,2 °/s · Dérive + 0,2 °/s.
  - Tout désactiver.
- **Mode test** : parcours guidé (boutons, pavé, dérive, calibration), journal dans files/tests.
- **Diagnostic** (dans le casque) : manette, pavé et boutons du casque, tête, en direct.
- **Diagnostic hors casque** : même chose sur l'écran du téléphone, avec données brutes.

## 3. MoonlightGVR
- **Pendant le stream** : barre « ⌨ Clavier · ⚙ Réglages · ✕ Quitter ».
  - ⚙ Réglages : taille de l'écran, distance, incurvé, dérive de la manette, fond (noir, gris,
    blanc, couleur R/V/B, réalité augmentée 0,6× / 1× / 3×, sol quadrillé), recentrer, quitter.
- **Paramètres Android de Moonlight** (hors casque), section Gear VR :
  - Manette Gear VR : pointeur / pavé façon ordinateur portable.
  - Écran incurvé · Manette dans la main gauche.
  - Image à l'envers ⚠ (voir remarques).
  - Réglage optique dans le casque → ouvre la mire du lanceur.
  - Diagnostic manette et casque.

## 4. PhotoGVR
- **Barre** : mode (photo / vidéo / panorama), déclencheur, flash (non/auto/oui/torche),
  🔭 objectif (0,6× / 1× / 3×), zoom − / +, ⚙ Paramètres, 🖼 Dernière, ✕ Quitter.
- **⚙ Paramètres** : format photo (4:3 / 16:9), résolution photo, qualité vidéo (720p/1080p/4K),
  minuteur (aucun / 3 / 5 / 10 s), grille, stabilisation vidéo, fond (noir, gris, blanc, sol). [local]

## 5. WebGVR
- **Barre** : ‹ › ⟳, adresse/recherche, ★ Favoris (ajouter, supprimer), ⌨ Clavier,
  🖥 Ordi / 📱 Mobile, ⚙ Réglages, ✕ Quitter.
- **⚙ Réglages** : le même panneau que MoonlightGVR (taille, distance, incurvé, dérive, fond…).
- **Questions des sites** : Autoriser / Refuser (micro, caméra, stockage, position, notifications…).

## Diffuser sur la télé (toutes les applis VR)
- Télé ou boîtier Google TV : installer et ouvrir **OpenGVR TV** (module `tv/`), sur le même réseau que le téléphone.
- Téléphone : lanceur → Configuration → **Diffuser sur la télé** (vaut pour toutes les applis ; aussi dans AnatoGVR, ⚙).
- Un point rouge en haut de l'image, dans le casque, rappelle que tout ce qui est affiché est visible sur la télé,
  y compris la caméra, les photos et les pages web. Image seulement, pas de son. Réseau local, sans chiffrement.
- Téléphones anciens (Galaxy S9…) : saccades et échauffement possibles.

## 5 bis. ExoGVR — menu Réglages
- Vitre : caméra ou décor, objectif, champ (grandeur nature / panoramique), taille, format, luminosité, calage de l'image.
- Affichage : opacité, taille des textes, sous-titres, points, couleurs contrastées, éclairs réduits, rouge de nuit.
- Commandes : aide à la visée, tir automatique, main, trait de visée, vibrations, amplitude de l'esquive.
- Son : effets, musique, opératrice, ambiance, son spatial.
- Partie : difficulté, coup de pouce, provenance des ennemis (120° / 200° / 360°), debout ou assis.
- Image : détails, lissage, finesse (les deux derniers au prochain lancement).

## 5 ter. AnatoGVR et AnatoM — roue dentée
AnatoM (sans casque) n'a que le pelage, les sources et les licences.
- Voir dans le casque, diffuser sur la télé (application OpenGVR TV ; avertissement sur les téléphones anciens), sources et licences.
- Hors réglages : corps (homme, femme, chat, chien) en haut, race de l'animal à droite (retenus d'une fois sur l'autre).
  La couche affichée au lancement est toujours « Sous la peau ».
- Pelage des animaux : transparent (par défaut, l'anatomie se voit au travers), illustration ou masqué.
- Fiche d'une race : vraie photo libre (Wikimedia Commons) avec auteur et licence, à toucher pour l'agrandir.

## 5 quater. StarAR — Réglages › Calibrer le nord
- Étoile Polaire, nord approximatif, étalonnage sur un tour. Le cap suit le gyroscope, retenu par la boussole (`Heading.java`, commun avec
  BinoclAR). Dans le casque (StarGVR), la boussole n'est plus écoutée après une calibration, jusqu'à la prochaine ouverture.

## 5 quinquies. StarAR — Réglages › Mon matériel
- Cadre dans le ciel : montage affiché (aucun, boîtier + objectif, boîtier + télescope, télescope + oculaire),
  focale du zoom, cadre horizontal ou vertical, Barlow ou réducteur (×0,5 à ×5).
- Boîtiers (taille du capteur), objectifs (focales), télescopes (diamètre, focale), oculaires (focale, champ
  apparent, 52° par défaut) : ajouter, toucher pour modifier ou supprimer.
- Fiche d'un astre › « Voir avec mon matériel » : aperçu du cadrage à l'échelle.

## 6. Lecteur « Vidéos et photos » (dans le lanceur)
- Format de l'image : plat, 180°, 360°, mono / 3D côte à côte / dessus-dessous (choix par fichier).

## 7. Réglages cachés (sans écran)
- Champ de vision rendu (50° par demi-œil) [partagé]
- Prédiction du mouvement de la tête (30 ms) [partagé]
- Densité de l'écran forcée (0 = celle d'Android) [partagé]
- Objectif du fond RA de chaque appli [local] (réglé par le défilement du fond)

## Remarques pour la refonte
1. **Taille / distance / incurvé** sont à 3 endroits (mire, panneau ⚙ des applis, préférences de
   Moonlight) et sont *locaux* : régler dans la mire ne change pas MoonlightGVR ni WebGVR.
2. **Dérive de la manette** est à 3 endroits (mire, page Manette, panneau ⚙ des applis).
3. **Image à l'envers** se règle seulement dans les préférences de Moonlight, mais elle est lue
   dans le lanceur (partagée) : le réglage de Moonlight est donc écrasé par celui du lanceur, qui
   n'a pas d'écran pour la régler. Doublon avec « Rotation de la caméra (RA) ».
4. **Fond** : chaque appli a le sien ; le lanceur a à la place « Fond du menu » + « AR Mode ».
5. **Main gauche** et **mode de la manette** n'existent que dans Moonlight.

## BinoclAR et BinoGVR

- **Filtrer** (bouton de la barre dans BinoclAR ; « Lieux affichés » dans les réglages de BinoGVR) : Habituel, Tout, Montagne, Points
  hauts, Eau, Randonnée, Escalade, Villes et monuments. BinoclAR permet aussi de choisir famille par famille (17), avec le nombre de
  lieux visibles et connus, et la **liste** de chaque famille du plus proche au plus lointain. « Chercher » a les mêmes familles ;
  à la voix ou au clavier, « lac », « cascade » ou « sentier » suffit. Une photo enregistrée se filtre aussi après coup.
- **Rivières et sentiers balisés** (rayon 20 km, 8 km pour les ruisseaux, 15 km pour les sentiers) : dessinés sur le relief là où il
  ne les cache pas ; l'itinéraire vers lequel on se fait guider passe en jaune. Les arbres et les bâtiments ne sont pas connus. Les
  sentiers ne sont pas dans l'affichage habituel. Ils ne servent jamais d'amer de recalage (`Routes.java`).
- **Affichage** : quantité de noms, lignes de crête. Distance : curseur à deux poignées en bas de
  l'écran (BinoclAR, aussi sur les photos) ; distance maximale dans les réglages (BinoGVR).
- **Recalage** : bouton « Recalage » (figer un lieu, amener le vrai dessous, valider). **Étalonnage avancé (3 amers)** :
  la même chose trois fois, dans des directions différentes ; mesure aussi la dérive du gyroscope et l'erreur de la
  boussole selon la direction, puis les compense (`Heading.java` dans gvrcore, filtre de Kalman). La précision estimée du cap
  s'affiche à côté du cap (« N 358° ±0,4° »). L'erreur de la boussole est gardée une journée ; le recalage survit à un
  passage de 3 minutes au plus dans la galerie ou une autre appli. Les touches de volume figent puis valident. Réglage fin à la main ; remise à zéro.
  Dans le casque (BinoGVR), la boussole est trop perturbée : elle ne sert qu'au départ, et n'est plus écoutée après le premier recalage.
- **Étalonner sur un tour** (facultatif ; BinoclAR, BinoGVR, StarAR, StarGVR) : viser un point réel et lointain, valider, faire un tour sur
  soi-même, viser le même point, valider. L'appli mesure l'erreur du gyroscope (environ 0,75 % sur un S9, soit 2,7° par tour) et la compense ;
  si la dérive est mal connue, elle demande un second tour dans l'autre sens. Gardé d'un lancement à l'autre, par appli (`Turn.java` dans gvrcore).
- **Lieu d'observation** : hauteur au-dessus du sol (étage, tour) ; regarder depuis un autre lieu (BinoclAR).
- **Sans réseau** (BinoclAR) : préparer un lieu à l'avance, recharger, effacer les données gardées.
- **Copie de secours** (facultative) : `BINO_SECOURS=https://…/` dans `~/.gradle/gradle.properties` à la compilation. Si un
  service d'origine (IGN, Terrain Tiles, Overpass) ne répond pas, l'appli y lit les mêmes données (`Net.java`).
- **Photos** : dossier `DCIM/BinoclAR`. Informations dans le JPEG : EXIF (position, altitude, direction), mots-clés
  `dc:subject`, et bloc XMP `bino:Paysage` (JSON compressé : orientation, champ, lieux, crêtes).
- **Partager** : comme fichier (photo complète, ou noms dessinés), pour que les messageries ne réduisent pas la photo et n'effacent pas
  ses informations ; la position part donc avec. « Image simple » : sans position.
- **Importer une photo** : position lue dans la photo (ou indiquée), lieu reconnu amené au centre, puis glisser et régler
  inclinaison et champ ; une copie est enregistrée, l'original ne change pas. Corbeille : 30 jours (Android 11 et plus).
- BinoGVR : gâchette = fiche ; gâchette tenue = jumelles ; glisser haut / bas = grossissement ; avant / arrière =
  caméra ou relief 3D ; Retour = menu.

## Mode debug (toutes les applis)

Désactivé par défaut ; remplace les versions « Debug » à part (`DebugMode.java` dans gvrcore).

- Applis du casque : un seul réglage pour toutes, OpenGVR › Configuration › **Mode debug** (aussi dans AnatoGVR, hors casque).
- BinoclAR, StarAR, AnatoM : chacune le sien, en bas de ses réglages.
- Activé : commandes d'essai par `adb shell am start … --ez/--ei/--ef`, mesures dans le journal Android, numéro de
  compilation affiché. BinoclAR enregistre aussi ses capteurs : `Android/data/org.opengvr.binoar/files/journaux/` (cinq
  derniers lancements, 15 minutes au plus chacun, sans la position), lisible par `adb pull`.
- Coupé : les commandes d'essai sont ignorées. Les compilations `assembleDebug` sont toujours en mode debug.
- **Envoyer les journaux au développeur** (visible en mode debug, toujours à la demande) : modèle, versions, journal Android de
  l'appli, plantages et mesures. Adresses, codes, coordonnées et courriels sont masqués avant l'envoi ; ni position, ni photo,
  ni réglage (`DebugReport.java`). Le lanceur envoie en une fois les journaux de toutes les applis du casque. AnatoM, sans
  accès au réseau, passe par le partage d'Android. Adresse d'envoi : `OPENGVR_JOURNAUX=https://…` dans
  `~/.gradle/gradle.properties` ; sans elle, l'option n'apparaît pas.
