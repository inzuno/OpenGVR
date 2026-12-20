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

À venir : vidéos depuis le NAS, pilotage de toutes les applications du téléphone avec la manette.

Testé sur Galaxy S9 (SM-G960F, Android 10), sans root.

## Contenu du dépôt

- `gvrcore/` : bibliothèque VR commune (aussi utilisée par MoonlightGVR, en sous-module git) :
  rendu stéréoscopique avec correction des lentilles Gear VR, suivi de la tête, pilote Bluetooth LE de la
  manette Gear VR, pavé du casque, écran de cinéma virtuel, mire de réglage, diagnostic.
- `launcher/` : l'application OpenGVR.

## Préparer le téléphone

Voir la section « Préparer le téléphone » de
[MoonlightGVR](https://github.com/inzuno/moonlightGVR/blob/gearvr/README_GEARVR.md) : il faut empêcher le
service Samsung Gear VR de lancer l'interface Oculus quand on branche le casque (appli Oculus installée, mode développeur Gear VR activé, Mirroring mode désactivé).

## Utilisation

1. Installer MoonlightGVR puis OpenGVR (les deux APK doivent être signés avec la même clé, c'est le cas des
   releases).
2. Dans MoonlightGVR, hors du casque : appairer le PC, ouvrir une fois sa liste de jeux, et cocher
   Paramètres > Casque Gear VR > **Mode Gear VR**.
3. Lancer OpenGVR, puis glisser le téléphone dans le casque.

| Commande | Action |
|---|---|
| Viser une tuile (manette ou regard) | la sélectionner |
| Gâchette, clic du pavé de la manette, tape sur le pavé du casque | ouvrir |
| Retour (manette ou casque) | page précédente |
| Glisser ←/→ sur la manette | page suivante / précédente |
| Home (manette) ou appui long sur le pavé du casque | recentrer |
| Home (appui long) | réalité augmentée : désactivée → caméra + menu → caméra seule |

Dans le lecteur : gâchette, clic du pavé ou tape sur le casque = lecture/pause, glisser ←/→ = reculer/avancer
de 10 s, glisser ↑/↓ = changer de format (si la détection automatique se trompe), Retour = quitter.

Réalité augmentée : la caméra arrière doit être dégagée (retirer le cache avant du casque si besoin).

## Compilation

JDK 17+ (avec javac) et SDK Android (plateforme 37) :

```
./gradlew :launcher:assembleDebug
```

## Licence

GPL v3.
