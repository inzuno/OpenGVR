# OpenGVR — lanceur VR libre pour Samsung Gear VR

OpenGVR redonne vie au **Samsung Gear VR** sans le logiciel Oculus/Meta (abandonné) : un lanceur en réalité
virtuelle, piloté avec la **manette Gear VR**, le **pavé du casque** ou le regard, qui affiche :

- les **jeux de vos PC** appairés dans [MoonlightGVR](https://github.com/inzuno/moonlightGVR), avec leurs jaquettes ;
  un clic lance directement le stream dans le casque ;
- les **applications Cardboard** installées ;
- les outils de **réglage optique** (mire) et de **diagnostic** de la manette.

À venir : lecteur de vidéos et photos 360° / 3D (y compris depuis le NAS), cinéma virtuel pour les films,
pilotage de toutes les applications du téléphone avec la manette.

Testé sur Galaxy S9 (SM-G960F, Android 10), sans root.

## Contenu du dépôt

- `gvrcore/` : bibliothèque VR commune (aussi utilisée par MoonlightGVR, en sous-module git) :
  rendu stéréoscopique avec correction des lentilles Gear VR, suivi de la tête, pilote Bluetooth LE de la
  manette Gear VR, pavé du casque, écran de cinéma virtuel, mire de réglage, diagnostic.
- `launcher/` : l'application OpenGVR.

## Préparer le téléphone

Voir la section « Préparer le téléphone » de
[MoonlightGVR](https://github.com/inzuno/moonlightGVR/blob/gearvr/README_GEARVR.md) : il faut empêcher le
service Samsung Gear VR de lancer l'interface Oculus quand on branche le casque.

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

## Compilation

JDK 17+ (avec javac) et SDK Android (plateforme 37) :

```
./gradlew :launcher:assembleDebug
```

## Licence

GPL v3.
