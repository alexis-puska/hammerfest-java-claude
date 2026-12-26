# Hammerfest – portage Java/libGDX

Portage hors ligne du jeu Flash « Les cavernes de Hammerfest » (Motion Twin, 2006) en Java/libGDX.

**Le plan complet et les décisions sont dans [PLAN.md](PLAN.md) : le lire avant toute tâche.**

## Décisions clés (détails dans PLAN.md)
- Build : Gradle Wrapper, projet généré avec gdx-liftoff (modules `core/`, `lwjgl3/`, `tools/`), Java 17.
- Données : JSON uniquement au runtime ; les XML d'origine ne servent que de source de conversion (`tools/`).
- Au lancement : menus (Jouer + options, Frigo, Quêtes, Intro, Statistiques), jamais directement en partie.
- Sauvegarde locale dans `save.json` (frigo, quêtes, familles débloquées, stats).
- Simulation dans `core` sans dépendance libGDX, entrées via `InputFrame` (prépare le multi).
- Contrôles : clavier et manette de jeu (`gdx-controllers`, classe `hammerfest.input.Gamepads`), convertis tous deux en `InputFrame`. Écran Commandes (menu principal) : manette d'Igor / de Sandy, action des 11 boutons réglables (façade, gâchettes, clics des sticks, View ; dont « Relancer le niveau » et « Quitter la partie »), vibrations, zone morte (`save.ControlSettings` dans `save.json`).
- Multi : hôte autoritaire, KryoNet, ouverture de port UPnP (weupnp) ; coop en ligne jusqu'à 4 joueurs (Igor, Sandy, Igorette, Sandette, dans l'ordre d'arrivée), les autres modes à 2.
- Nom de joueur saisi depuis le menu principal (Profil, stocké dans `save.json` avec un `playerId`), obligatoire pour le multi : affiché dans l'annonce des parties, envoyé à l'hôte qui accepte/refuse la connexion, et nom de l'hôte affiché au joueur qui rejoint.

## Commandes
- `./gradlew lwjgl3:run` : lancer le jeu (dossier de travail `assets/`, `save.json` y est écrit).
- `./gradlew build` : compiler et lancer les tests.
- `./gradlew lwjgl3:dist` : jar exécutable unique `dist/Hammerfest.jar` (double-clic ; Java 17+ requis ; `save.json` et `hammerfest-erreur.log` écrits à côté du jar).
- `./gradlew lwjgl3:packageWindows` : application Windows autonome sans Java installé (jpackage + jlink) : `dist/Hammerfest/Hammerfest.exe` et `dist/Hammerfest-<version>-windows.zip` ; sauvegarde dans `dist/Hammerfest/app/`. Sur PC hybride, l'exe demande la carte graphique dédiée à Windows (préférence par application, à partir du 2e lancement).
- Version du jeu : `projectVersion` de `gradle.properties` (écran titre, titre de la fenêtre, nom du zip, release GitHub), lue par `hammerfest.Version` ; à augmenter à chaque lot de corrections livré (0.2.0 → 0.2.1…, 0.3.0 pour une grosse évolution). Ne pas confondre avec `Net.PROTOCOL_VERSION` (compatibilité en ligne), à augmenter quand les messages réseau ou `RenderFrame` changent.
- `./gradlew lwjgl3:piJar` puis `./package-raspberrypi.sh` (Linux seulement : CI ou WSL) : paquets Raspberry Pi 4 / 5 `dist/Hammerfest-<version>-raspberrypi-arm64.tar.gz` et `-arm32.tar.gz` (pages d'atlas en ETC2 par `tools:compressSpritesEtc2`, Java 17 ARM fourni, lanceur `lwjgl3/raspberrypi/hammerfest.sh` : options `--gles --borderless --fullscreen` du lanceur (plein écran en fenêtre sans bords de la taille de l'écran : le plein écran exclusif reste noir sur Pi 4), X par `xinit` depuis la console de RetroPie). `install-retropie.sh` du paquet (utilisateur pi, sans sudo) : entrée du menu Ports d'EmulationStation par `runcommand`, logo et description dans `gamelist.xml`, installe X si besoin (`--desinstaller` pour retirer).
- CI GitHub Actions (`.github/workflows/build.yml`) : job `windows` (`build` + `lwjgl3:packageWindows`) et job `raspberrypi` (Linux, paquets Pi) à chaque PR et push sur `main` ; un push sur `main` remplace en plus les fichiers de la pré-release `latest` (job `release`, liens « Télécharger » du README).
- `./gradlew tools:convertData` : régénérer `assets/data/**.json` depuis les XML ; `./gradlew tools:copyAssets` : copier images et sons.
- `./rebuild-exports.sh [étape] [--pack]` : recrée les dossiers non versionnés de la chaîne des sprites (`build/swf-export`, `build/upscale`) après archivage, 3 à 4 h (README, « Retravailler les sprites »). Outils FFDec 26.3.0 et waifu2x 20220728 versionnés dans `.tools/` (licences dans `.tools/README.md`) ; `./install-tools.sh --force` les retélécharge en recours (zip GitHub de FFDec 26.3.0 = 26.2.1 en réalité).
- `./gradlew tools:packSprites` : atlas de sprites depuis l'export FFDec de `build/swf-export/` (voir PLAN.md, « Commandes sprites »).
- `./gradlew tools:compressSprites` : pages d'atlas compressées en DXT5 (`assets/sprites/*.zktx`, générées et non versionnées, lancé automatiquement après `packSprites` et avant `lwjgl3:jar` / `lwjgl3:run`) ; le jeu les lit à la place des PNG (4 fois moins de mémoire graphique), le jar n'embarque qu'elles.
- `./export-intro.sh` (FFDec, lancé par l'utilisateur) puis `./gradlew tools:packIntro` : introduction (intro.swf puis introDesert.swf) dans `assets/intro/*.json` et l'atlas `assets/sprites/intro.atlas` ; rejouée par `hammerfest.intro.IntroPlayer` (timelines Flash) et `IntroScripts` (ActionScript porté à la main), écran `IntroScreen` (entrée Intro du menu principal).
- `./gradlew tools:lifeIcons` : icônes de vie de Sandy, Igorette et Sandette (coop en ligne) dans `assets/images/lives/`, depuis l'export FFDec du clip des chapeaux (Igorette et Sandette : `./export-variants.sh igorette sandette`).
- `./gradlew tools:upscaleGfx` : fonds et dalles agrandis ×2 par IA (waifu2x sur le processeur, jamais sur la carte graphique : plantage de Windows) dans `assets/images/hd/`.
- JSON : classes de données POJO lues/écrites par Jackson (`hammerfest.json.Jsons`), jamais de JsonValue manuel.
- Textes du portage : `Tr.t("texte français")` (`hammerfest.ui.Tr`), traductions en/es dans `assets/data/lang/ui.json` (vérifié par `TrTest`).

## Entraînement
- Touche **7** en partie, ou bouton de manette réglé sur « Relancer le niveau » (en local, hors Time Attack, Tubercourse et SoccerFest) : relance le niveau en cours (`Game.restartLevel`, `GameScreen`) ; ennemis, objets et script au départ, joueurs à leur point d'apparition avec les vies, lettres CRISTAL, score et bonus permanents de l'entrée du niveau ; même hasard (sens de départ des ennemis, objets).

## Contournements temporaires (à supprimer en fin de portage)
- Touche **1** en partie : saut au niveau suivant (`Game.debugSkipLevel`, `GameScreen`), pour les tests manuels.
- Touche **2** en partie : une vie de plus pour chaque joueur (`Game.debugAddLife`, `GameScreen`), pour les tests manuels.
- Touche **3** en partie : une lettre CRISTAL manquante au hasard pour chaque joueur (`Game.debugAddLetter`, `GameScreen`), pour tester le mot complet et sa vie en plus.
- Touche **5** en partie : la lettre CRISTAL suivante dans l'ordre pour chaque joueur (bonus PARFAIT au mot complet).
- Touche **6** en partie : bouclier bleu de 2 minutes pour chaque joueur (`Game.debugShield`, `GameScreen`), insensible aux ennemis, pour tester les niveaux difficiles (framboises…).
- Touche **4** en partie : affiche / masque sous chaque ennemi son rang dans l'ordre d'élimination du niveau parfait (`Game.perfectOrder`, `GameView.debugOrder` ; jaune si l'ordre tient encore, rouge sinon).

## Sources de référence
Dans `original_sources/` (sources d'origine, lecture seule) :
- `hammerfest-master/` : code MotionTypes d'origine (`class/hammer/`), XML, assets, swf/fla.
- `mtypes-master/` : compilateur MotionTypes.
- `gs-rest-service-master/` : guide Spring « Building a RESTful Web Service » (licence Apache 2.0), non utilisé par le portage.
- Licence : CC BY-NC-SA 4.0 (non commercial, attribution Motion Twin).
