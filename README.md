# Hammerfest – portage Java / libGDX

Portage hors ligne du jeu Flash **« Les cavernes de Hammerfest »** (Motion Twin, 2006) en Java 17 avec libGDX :
Aventure, Apprentissage, Time Attack, SoccerFest et Tubercourse ; frigo, quêtes et statistiques sauvegardés en
local ; jeu à deux sur le même poste, ou en ligne jusqu'à quatre en multi coopératif (Igor, Sandy, Igorette et
Sandette ; un joueur coupé revient sur son personnage) ; clavier et manettes Xbox / PlayStation.

Le plan, les choix techniques et l'état du portage sont décrits dans [PLAN.md](PLAN.md).

## Télécharger

[![build](https://github.com/alexis-puska/hammerfest-java-claude/actions/workflows/build.yml/badge.svg)](https://github.com/alexis-puska/hammerfest-java-claude/actions/workflows/build.yml)

| Version                                   | Téléchargement                                                                                                         | Utilisation                                         |
|-------------------------------------------|------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------|
| **Windows** (sans Java à installer)       | `Hammerfest-<version>-windows.zip` sur la [page de la version](https://github.com/alexis-puska/hammerfest-java-claude/releases/tag/latest) | dézipper, puis lancer `Hammerfest/Hammerfest.exe`   |
| **Raspberry Pi 4 / 5** (test, sans Java à installer) | `Hammerfest-<version>-raspberrypi-arm64.tar.gz` (système 64 bits) ou `-arm32.tar.gz` (32 bits) sur la [page de la version](https://github.com/alexis-puska/hammerfest-java-claude/releases/tag/latest) | `tar xzf <paquet> && ./Hammerfest/hammerfest.sh` |
| **Jar** (Windows, Linux, macOS ; Java 17+) | [Hammerfest.jar](https://github.com/alexis-puska/hammerfest-java-claude/releases/download/latest/Hammerfest.jar)       | double-clic ou `java -jar Hammerfest.jar`           |

Ces fichiers sont reconstruits automatiquement par GitHub Actions à chaque push sur `main`
([page de la version](https://github.com/alexis-puska/hammerfest-java-claude/releases/tag/latest)). L'exe n'étant pas
signé, Windows SmartScreen peut afficher un avertissement : *Informations complémentaires > Exécuter quand même*.
Le numéro de version (`projectVersion` de `gradle.properties`) figure dans le nom des paquets, le titre de la version
GitHub, l'écran titre du jeu et le titre de sa fenêtre.

## Prérequis

- **JDK 17** (pas seulement un JRE) : le build impose une chaîne d'outils Java 17 que Gradle doit trouver sur le
  poste (`JAVA_HOME` ou installation standard), par exemple [Eclipse Temurin 17](https://adoptium.net/).
- Rien d'autre à installer : Gradle est fourni par le wrapper (`gradlew`, `gradlew.bat`), qui télécharge la bonne
  version au premier lancement.

Sous Windows, utiliser `gradlew.bat` (invite de commandes, PowerShell) ou `./gradlew` (Git Bash). Les exemples
ci-dessous utilisent `./gradlew`.

## Compiler

```bash
./gradlew build
```

Compile les trois modules et lance les tests. Les modules :

| Module   | Rôle                                                                 |
|----------|----------------------------------------------------------------------|
| `core`   | le jeu : simulation, écrans, rendu, réseau                           |
| `lwjgl3` | lanceur desktop (fenêtre, manettes, UPnP) et empaquetage             |
| `tools`  | conversion des données et des sprites (inutile pour jouer)           |

## Lancer le jeu

### En ligne de commande

```bash
./gradlew lwjgl3:run
```

Le dossier de travail est `assets/` : la sauvegarde `assets/save.json` y est créée.

La fenêtre s'ouvre en ×2 (840 × 1088, la résolution des sprites, donc le plus net) si l'écran le permet. Agrandie ou
en plein écran, l'image suit la taille de la fenêtre. *Options > Affichage* la remet en ×1 ou ×2 sans relancer le jeu.

**F11** passe en plein écran et en revient, dans les menus comme en partie (aussi *Options > Affichage*) ; le choix est
repris au lancement suivant.

### Depuis un IDE

**IntelliJ IDEA**
1. *File > Open* et choisir le dossier du projet (le `build.gradle` racine) ; accepter l'import Gradle.
2. *File > Project Structure > Project* : SDK = JDK 17.
3. Lancer, au choix :
   - la tâche Gradle **`lwjgl3 > Tasks > application > run`** (fenêtre Gradle), qui règle déjà le dossier de travail ;
   - ou une configuration *Application* :
     - *Module* : `hammerfest.lwjgl3.main`
     - *Main class* : `hammerfest.lwjgl3.Lwjgl3Launcher`
     - *Working directory* : `<projet>/assets` (**obligatoire** : le jeu y lit ses images, sons et données).

**Eclipse** : *File > Import > Gradle > Existing Gradle Project*, puis lancer la tâche `lwjgl3 > application > run`
depuis la vue *Gradle Tasks* (ou une configuration *Java Application* sur `hammerfest.lwjgl3.Lwjgl3Launcher` avec
`assets/` comme dossier de travail, onglet *Arguments*).

**VS Code** (Extension Pack for Java + Gradle for Java) : ouvrir le dossier, puis lancer `lwjgl3 > run` depuis la vue
Gradle.

### Raccourci de test

En partie, la touche **1** passe au niveau suivant (aide aux tests manuels, retirée en fin de portage).

## Créer la version à distribuer

GitHub Actions ([`.github/workflows/build.yml`](.github/workflows/build.yml)) le fait à chaque PR et à chaque push sur
`main` : compilation, tests puis `lwjgl3:packageWindows` sous Windows, et paquets Raspberry Pi sous Linux
(`lwjgl3:piJar`, `package-raspberrypi.sh`). Les fichiers sont joints au run (onglet
*Actions*) ; pour un push sur `main`, ils remplacent aussi ceux de la pré-release
[`latest`](https://github.com/alexis-puska/hammerfest-java-claude/releases/tag/latest) (liens de
[Télécharger](#télécharger)). En local :

### Jar exécutable unique (Java 17+ requis chez le joueur)

```bash
./gradlew lwjgl3:dist
```

Produit `dist/Hammerfest.jar` (jeu et ressources dans un seul fichier) : double-clic ou
`java -jar Hammerfest.jar`. `save.json` et, en cas de plantage, `hammerfest-erreur.log` sont écrits à côté du jar.

### Application Windows autonome (sans Java installé)

```bash
./gradlew lwjgl3:packageWindows
```

Utilise `jpackage` et `jlink` du JDK 17 (aucun autre outil : pas de WiX, ce n'est pas un installateur). Produit :

- `dist/Hammerfest/Hammerfest.exe` : le jeu, avec un Java réduit embarqué dans `dist/Hammerfest/runtime/` ;
- `dist/Hammerfest-<version>-windows.zip` : le même dossier zippé, à envoyer tel quel (le joueur dézippe et lance
  l'exe) ; les zips des versions précédentes sont retirés de `dist/`.

La sauvegarde de l'exe est `dist/Hammerfest/app/save.json` ; elle est conservée quand on reconstruit, et le zip
n'en contient pas.

### Raspberry Pi 4 et 5 (sans Java installé, version de test)

```bash
./gradlew lwjgl3:piJar          # jar avec les pages d'atlas en ETC2 (tools:compressSpritesEtc2, ~2 min)
./package-raspberrypi.sh        # sous Linux seulement (CI GitHub ou WSL)
```

Les Pi 4 et 5 ne gèrent pas les textures DXT5 du jeu sur ordinateur : `tools:compressSpritesEtc2` recompresse les
pages d'atlas en ETC2 (format d'OpenGL ES 3, même taille que DXT5) dans `tools/build/etc2/sprites/`, et `piJar` les
embarque à leur place. Le script produit `dist/Hammerfest-<version>-raspberrypi-arm64.tar.gz` (système 64 bits) et
`-arm32.tar.gz` (système 32 bits, image RetroPie classique), chacun avec un Java 17 ARM (Temurin, téléchargé une fois
dans `build/raspberrypi/`) et le lanceur `hammerfest.sh` : OpenGL ES (`--gles`), plein écran (`--fullscreen`, en fenêtre sans bords de la taille de l'écran par `--borderless`), affichage
X du bureau rejoint s'il est déjà lancé, sinon démarré par `xinit` depuis la console (RetroPie, Recalbox), journal dans `hammerfest.log`. Chez le testeur :
`tar xzf <paquet> && ./Hammerfest/hammerfest.sh`. Sous RetroPie, `./Hammerfest/install-retropie.sh` ajoute le jeu au
menu Ports d'EmulationStation (lancement à la manette, logo et description ; `--desinstaller` pour le retirer).

## Sauvegarde d'exemple

[`save_exemple/save-toutes-quetes.json`](save_exemple/) est une sauvegarde toute prête : les 76 quêtes
terminées (donc toutes les options et tous les modes qu'elles débloquent) et chacun des 353 objets à 99 exemplaires
dans le frigo. Pratique pour tester sans tout débloquer.

Le jeu lit sa sauvegarde dans un fichier nommé **`save.json`** ; il suffit d'y copier l'exemple, jeu fermé.
L'emplacement dépend de la façon dont le jeu est lancé :

| Lancement                                                        | Emplacement de `save.json`        |
|------------------------------------------------------------------|-----------------------------------|
| `./gradlew lwjgl3:run`, ou depuis l'IDE (dossier de travail `assets/`) | `assets/save.json`          |
| jar : `dist/Hammerfest.jar`                                      | `dist/save.json` (à côté du jar)  |
| exe : `dist/Hammerfest/Hammerfest.exe`                           | `dist/Hammerfest/app/save.json`   |

```bash
cp save_exemple/save-toutes-quetes.json assets/save.json                # Gradle / IDE
cp save_exemple/save-toutes-quetes.json dist/Hammerfest/app/save.json   # exe (après packageWindows)
```

Sous Windows sans Git Bash : `copy save_exemple\save-toutes-quetes.json assets\save.json`.

La sauvegarde existante est remplacée : la renommer d'abord pour la garder. `assets/save.json` n'est pas versionné
(`.gitignore`).

## Régénérer les données (développeurs)

Les données du jeu (`assets/`) sont déjà générées et versionnées ; ces commandes ne servent que pour modifier la
conversion. Elles lisent les sources d'origine de `original_sources/`.

```bash
./gradlew tools:convertData   # niveaux, objets, quêtes, textes : XML d'origine -> assets/data/**.json
./gradlew tools:copyAssets    # images et sons d'origine -> assets/
./gradlew tools:packSprites   # atlas de sprites depuis l'export FFDec (build/swf-export/)
```

`tools:packSprites` a besoin de l'export des SWF d'origine : voir
[Retravailler les sprites](#retravailler-les-sprites-ffdec) en fin de document.

## Contrôles

| Action          | Igor                  | Sandy (2 joueurs) | Manette (par défaut)          |
|-----------------|-----------------------|-------------------|-------------------------------|
| Se déplacer     | flèches gauche/droite | D / G             | croix ou stick gauche         |
| Sauter          | flèche haut           | R                 | A / Croix                     |
| Bombe           | Espace, Ctrl, Entrée  | A                 | X / Carré, RB / R1            |
| Bombe en haut   | flèche bas            | F                 | Y / Triangle, LB / L1         |
| Carte           | C                     | C                 | B / Rond                      |
| Pause           | P                     | P                 | Menu / Options                |
| Quitter la partie | Échap               | Échap             | aucun bouton (à régler)       |
| Relancer le niveau | 7                  | 7                 | aucun bouton (à régler)       |

Les boutons de la manette (façade, gâchettes, clics des sticks, View / Create) se règlent dans le menu
**Commandes**, avec les vibrations et la zone morte du stick. Les actions « Relancer le niveau » et
« Quitter la partie » (retour au menu, comme Échap) peuvent y être données à un bouton, par exemple View / Create :
utile sans clavier (RetroPie).

**S'entraîner** : en partie, la touche **7** (ou le bouton réglé sur « Relancer le niveau ») relance le niveau en cours. Les ennemis repartent toujours du même endroit et
dans le même sens ; les joueurs reviennent à leur point d'apparition avec les vies, les lettres CRISTAL, le score et les
bonus permanents qu'ils avaient en entrant dans le niveau. Sans effet en ligne, en Time Attack, en Tubercourse et au
SoccerFest.

## Arborescence

```
assets/            ressources du jeu (données JSON, atlas, sons, polices, interface)
core/              code du jeu
lwjgl3/            lanceur desktop et empaquetage
tools/             conversion des données et des sprites, audits
save_exemple/      sauvegarde d'exemple (toutes les quêtes, un objet de chaque type)
original_sources/  sources d'origine (lecture seule) : jeu Motion Twin, compilateur MotionTypes
```

## Licence

Le jeu d'origine et ses ressources sont de **Motion Twin**, publiés sous licence
[CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/) : ce portage en reprend la licence. Usage
non commercial uniquement, attribution à Motion Twin, partage dans les mêmes conditions.

## Retravailler les sprites (FFDec)

Inutile pour compiler, jouer ou distribuer : les atlas finis sont déjà dans `assets/sprites`. Cette chaîne ne sert
qu'à modifier la façon dont les graphismes d'origine sont convertis. Les outils sont versionnés dans `.tools/` ; les
dossiers de travail ne le sont pas (`.gitignore`) et se recréent ainsi :

| Dossier              | Contenu                                         | Recréé par                     |
|----------------------|-------------------------------------------------|--------------------------------|
| `.gradle/`, `build/` | caches et compilation                           | Gradle, automatiquement        |
| `build/swf-export/`  | export XML et PNG des SWF d'origine (~4 Go)     | `./rebuild-exports.sh` (étapes 2 à 7) |
| `build/upscale/`     | images agrandies par waifu2x (cache)            | `./rebuild-exports.sh`         |

Toutes les commandes se lancent depuis la racine du projet, dans **Git Bash** (les scripts `.sh` sont en bash).
Prévoir environ 4,5 Go d'espace disque et 3 à 4 heures au total.

**Archiver le projet** : `build/`, `*/build/`, `.gradle/` et `dist/` peuvent être laissés de côté (plus de 4 Go). Pour
tout recréer ensuite :

```bash
./rebuild-exports.sh    # build/swf-export et build/upscale (reprise après interruption : ./rebuild-exports.sh <étape>)
```

Le script enchaîne les étapes ci-dessous sauf les atlas (`--pack` en 2e argument pour les refaire aussi) et finit par
un `git status` : les fichiers versionnés qu'il réécrit (polices, dalles, `images/hd`, intro) doivent sortir
identiques.

### 1. Outils

- **JPEXS FFDec 26.3.0** et **waifu2x-ncnn-vulkan 20220728** : versionnés dans `.tools/ffdec/` (`ffdec-cli.jar`) et
  `.tools/waifu2x/` (`waifu2x-ncnn-vulkan.exe`), licences et sources dans [`.tools/README.md`](.tools/README.md).
  Recours si le dossier est abîmé : `./install-tools.sh --force` les retélécharge (le zip de FFDec 26.3.0 publié
  sur GitHub contient en fait la 26.2.1 : le script affiche la version installée ; `FFDEC_VERSION=26.6.0` pour une
  autre version, non testée sur cette chaîne).
- **ImageMagick 7** (commande `magick`), seulement pour redessiner les images de l'écran Commandes (étape 8).
- **Node.js**, seulement pour les scripts d'audit (`tools/audit/`).

Pour alléger les commandes suivantes :

```bash
FFDEC="java -jar .tools/ffdec/ffdec-cli.jar"
mkdir -p build/swf-export
```

### 2. Export des SWF en XML

```bash
for lib in anims gfx ending; do
  $FFDEC -swf2xml original_sources/hammerfest-master/swf/_$lib.swf build/swf-export/$lib.xml
done
```

### 3. Clips figés

```bash
./gradlew tools:freezeNested
```

Écrit `build/swf-export/<lib>-frozen.xml` : clips imbriqués pilotés par script (tête d'Igor, arme…) réduits à une
image, textes par défaut des champs vidés, éléments affichés à la demande retirés, clips qui se suppriment à la fin de
leur animation retirés à cette image.

### 4. Images des sprites

```bash
./export-frozen.sh anims
./export-frozen.sh ending
./export-gfx.sh   # même chose pour gfx, plus les polices assets/fonts/hammerfest.ttf et satans.ttf
```

Après une modification de `FreezeNested` qui ne touche que quelques sprites, inutile de tout réexporter :
`./export-frozen.sh anims 1755 1758 1792` (identifiants des sprites, ici la fraise) ne remplace que ceux-là (à 100 et 200 %), puis
`./gradlew tools:packSprites -Plibs=anims`.

### 4 bis. Sprites en haute résolution

Les clips que le jeu affiche très agrandis sont exportés avec un zoom, pour ne pas être flous. Ils sont listés dans
[`tools/sprites-hd.txt`](tools/sprites-hd.txt), pour l'instant le seul diamant du niveau parfait, à ×4 :

```bash
./export-hd.sh                   # build/swf-export/<lib>-hd (après ./export-frozen.sh)
```

`tools:packSprites` prend ensuite ces images à la place de celles à 100 %. Il s'arrête avec un message si elles
manquent.

Le jeu s'affiche en ×2 : `anims` (joueurs, ennemis, objets) et les variantes du joueur, vectoriels dans le SWF, sont
aussi exportés à 200 % (une à deux heures) :

```bash
./export-x2.sh                   # build/swf-export/anims-x2 et anims-<variante>-x2 (après les étapes 4 et 5)
```

`tools:packSprites` prend les dossiers `-x2` quand ils existent. Un clip trop grand pour une page d'atlas une fois
zoomé (la bande de nuages) reste à 100 %. `gfx` (fonds en images bitmap) et `ending` restent à 100 %.

### 5. Variantes du joueur (Sandy, Igorette, Sandette, chapeaux, tenues de foot, collier, sans arme)

```bash
./gradlew tools:playerVariants   # build/swf-export/anims-<variante>.xml
./export-variants.sh             # images des 33 variantes et de leur version avec la carotte (environ 1 min chacune)
```

`./export-variants.sh igor-lock sandy-lock` n'exporte que les variantes données ;
`./gradlew tools:playerVariants -Pvariants=sandette,sandette-lock` ne prépare que celles-là, et
`./gradlew tools:packSprites -Plibs=none -Pvariants=…` n'assemble que leurs atlas.

### 6. Sons

```bash
$FFDEC -format sound:mp3_wav -export sound build/swf-export/sounds original_sources/hammerfest-master/swf/_sounds.swf
./gradlew tools:copySounds       # -> assets/sounds
```

### 7. Dalles et atlas

```bash
./gradlew tools:tileSkins        # les 63 dalles et embouts, depuis l'export de gfx
./gradlew tools:packSprites      # assets/sprites/<lib>.json + .atlas + pages PNG (environ 25 min)
```

`./gradlew tools:packSprites -Plibs=ending` n'assemble que les bibliothèques données (sans les variantes du
joueur), beaucoup plus vite.

### 8. Images de l'écran Commandes (facultatif)

```bash
./tools/ui/pad-images.sh         # assets/ui/pad-*.png et btn-*.png (ImageMagick)
```

Le détail de chaque étape (ce qui est figé, recalé ou retiré, et pourquoi) est dans [PLAN.md](PLAN.md),
section « Chaîne des sprites ».
