# Hammerfest → Java/libGDX : plan et état du portage

Version hors ligne fidèle des « Cavernes de Hammerfest » (Motion Twin, 2006) en Java 17 / libGDX, avec frigo,
quêtes et statistiques gérés localement, multi coopératif sur le même poste et en ligne.
Licence des sources d'origine : CC BY-NC-SA 4.0 (non commercial, attribution Motion Twin, même licence).

## Sources d'origine (`original_sources/`)

Sources de référence, lues seulement (jamais modifiées ni chargées par le jeu) :
- `hammerfest-master/` : jeu d'origine de Motion Twin. Code MotionTypes (`class/hammer/`, référence de tout le
  portage), XML des niveaux, objets, quêtes et textes (`xml/`, convertis par `./gradlew tools:convertData`), SWF/FLA
  des graphismes et des sons (`swf/`, exportés par FFDec, voir « Chaîne des sprites »).
- `mtypes-master/` : compilateur MotionTypes ; `lib/PersistCodec.mt` est la référence du décodeur des niveaux
  (`tools/PersistCodec`).
- `gs-rest-service-master/` : guide Spring « Building a RESTful Web Service » (Apache 2.0), présent à l'origine,
  non utilisé.

Les chemins sont centralisés dans `tools/build.gradle` (`sourceDir`), `export-gfx.sh` et les tests de `tools/`.

## Décisions

- **Build** : Gradle Wrapper 8.14.3, projet de type gdx-liftoff, modules `core` (jeu), `lwjgl3` (lanceur desktop),
  `tools` (conversion des données et des sprites). libGDX 1.13.5, Java 17.
- **Données** : JSON uniquement au runtime (`assets/data/**`), lus et écrits par Jackson (`hammerfest.json.Jsons`) dans
  des classes POJO (`LevelData`, `QuestDef`, `ItemFamily`, `PortalData`, `SaveData`…). Les XML d'origine ne servent
  qu'à la conversion (`./gradlew tools:convertData`).
- **Simulation** : `core/.../sim`, sans dépendance libGDX, à pas fixe de **32 cycles/s** (`Data.SECOND = 32`, `tmod = 1`),
  déterministe (RNG à graine). Sens de départ des ennemis au hasard (abricot : toujours à gauche), sauf en Time Attack
  (`Game.fl_static`, 0.2.21 : marcheurs à droite, volants à gauche), comme dans l'original. Les clips Flash qui jouent seuls (effets, décors, boucles) suivent la cadence du
  SWF d'origine, **40 images/s** (`Const.CLIP_FRAMES_PER_CYCLE`, `Const.clipAge`) ; les effets attachés par
  `FxManager.attachFx` avancent eux d'une image par cycle (`Animation.update` fait `nextFrame()`, qui arrête la lecture
  automatique : `FxPlayer`), sauf ceux attachés directement (`FxPlayer.SELF_PLAYING`). Toutes les entrées passent par `InputFrame` (1 octet de bits), en solo comme en multi.
- **Rendu** : `GameView` dessine uniquement à partir d'un `RenderFrame` (liste de dessin générique), en solo comme en
  ligne. Les sprites viennent de l'export FFDec des SWF d'origine, rejoués avec les matrices Flash.
- **Au lancement** : écran titre puis menus, jamais directement en partie.
- **Sauvegarde** : `save.json` (frigo, quêtes, familles/options/modes débloqués, stats, nom et identifiant du joueur,
  réglages des manettes). À côté du jar ou de l'exe.
- **Multi en ligne** : hôte qui fait foi, KryoNet, ouverture de port par UPnP (weupnp). Pas de serveur d'annonce ni
  de relais : par Internet, les joueurs se passent l'adresse IP de l'hôte.

## Commandes

- `./gradlew lwjgl3:run` : lancer le jeu (dossier de travail `assets/`).
- `./gradlew build` : compiler et lancer les tests.
- `./gradlew lwjgl3:dist` : jar unique `dist/Hammerfest.jar` (Java 17 requis).
- `./gradlew lwjgl3:packageWindows` : application autonome sans Java installé (jpackage + jlink) :
  `dist/Hammerfest/Hammerfest.exe` et `dist/Hammerfest-<version>-windows.zip` (version : `projectVersion`) (zip sans sauvegarde ; la sauvegarde de l'exe,
  `dist/Hammerfest/app/save.json`, est conservée d'une reconstruction à l'autre).
  Sur un PC hybride (carte intégrée + dédiée), `Hammerfest.exe` demande la carte « Hautes performances » à Windows
  (`Lwjgl3Launcher.preferHighPerformanceGpu` : valeur `GpuPreference=2;` dans
  `HKCU\Software\Microsoft\DirectX\UserGpuPreferences`, écrite seulement si absente, effective au lancement suivant ;
  rien pour java.exe/javaw.exe).
- CI GitHub Actions (`.github/workflows/build.yml`, runner Windows) : `build` + `lwjgl3:packageWindows` à chaque PR
  et push sur `main`, fichiers joints au run ; un push sur `main` les publie dans la pré-release glissante `latest`
  (tag déplacé à chaque fois), cible des liens « Télécharger » du README.
- `./gradlew tools:convertData` : JSON depuis les XML ; `./gradlew tools:copyAssets` : images (hors dalles) et sons.
- `./export-intro.sh` (FFDec, sur le poste) puis `./gradlew tools:packIntro` : introduction (voir « Introduction »).

## Chaîne des sprites (FFDec, sur le poste)

FFDec (`.tools/ffdec/ffdec-cli.jar`) ne peut être lancé que par l'utilisateur.

1. Export initial : `-swf2xml original_sources/hammerfest-master/swf/_<lib>.swf build/swf-export/<lib>.xml` et
   `-format sprite:png -export sprite build/swf-export/<lib> …` (lib = `anims`, `gfx`, `ending`).
2. `./gradlew tools:freezeNested` écrit `build/swf-export/<lib>-frozen.xml` :
   - clips imbriqués figés par script (tête `head`, costume `skin`, arme `currentWeapon`) réduits à une image ;
   - clips qui jouent une fois puis s'arrêtent figés sur leur dernière image (`PLAY_ONCE` : Igor dans l'ascenseur de
     fin, sinon FFDec le fait boucler et `SwfLayout` le dessine en couche par-dessus les portes) ;
   - clips imbriqués qui se suppriment à la fin de leur animation (stop + removeMovieClip) retirés de leur parent à cette
     image (`finishedChildren`, 0.2.19) : mort de Tuberculoz (clip 2457), dont la bouffée de fumée du début (2422, 13
     images) revenait en boucle puis restait figée sur le tas de cendres. Original vérifié dans Ruffle : une seule bouffée ;
   - clips joués une seule fois et dessinés en couche par le jeu (0.2.19) : départ à l'image où l'animation les pose
     (`Sprites.layerAge` : éclats de l'apparition de Tuberculoz, pirouette d'Igor inactif) ou au début de l'état
     (`Sprites.stateClock` : grimace de l'abricot), et non à l'apparition de l'entité ; les boucles gardent `animClock` ;
   - textes par défaut des champs vidés (« pouet », « blabla »… : le jeu dessine le vrai texte) ;
   - enfants affichés à la demande retirés (`HIDDEN_CHILDREN` : lettres EXTEND du bandeau, jauge et pointeur de la carte ;
     `HIDDEN_IN_SUBS`, dans les sous-clips « sub » : balle de la fraise, redessinée par `SwfLayout.toggleLayers` comme
     couche `part` que seule la fraise qui tient la balle affiche, `RenderFrame.EXTRA_BALL`).
   Puis FFDec `-xml2swf` vers `_<lib>-frozen.swf` et réexport des PNG (`./export-frozen.sh <lib> [ids…]` pour anims et
   ending, `./export-gfx.sh` pour gfx, qui exporte aussi les
   polices `hammerfest.ttf` et `satans.ttf`).
3. Variantes du joueur : `./gradlew tools:playerVariants` puis `./export-variants.sh [variantes…]` :
   `igor`, `sandy`, `soccer1`, `soccer2`, chapeaux `head2`…`head6`, avec collier `<v>-chourou`, sans arme `<v>-lock`, et chacune avec la carotte d'Igor `<v>-carot` (sprite 479, famille 108 ou objet 102 ; cachée dans les autres).
4. `./gradlew tools:tileSkins` : les 63 dalles et embouts (habillage n = image n ; les PNG fournis avec les sources
   sont mal numérotés). Bitmaps d'origine lus dans `build/swf-export/gfx.xml` (`SwfBitmaps` : Lossless, DefineBits +
   JPEGTables, JPEG2, JPEG3) : les PNG de FFDec lissent les bitmaps et les décalent d'un demi-pixel (corps flou,
   embout d'une ligne trop bas, sans son contour du bas). Seuls les habillages vectoriels 20, 21, 41 et 42 sont cadrés
   dans l'export FFDec, à (5, 5) sous sa marge.
5. `./gradlew tools:packSprites` (lance `layoutSprites`) : `assets/sprites/<lib>.json` (`SpriteLibrary`) + atlas.
   - `SwfLayout` : cadres recalés sur les PNG, sous-clips « sub », clips qui jouent seuls en boucle (`LOOP_CLIPS`,
     sous-clip à une image dont l'enfant boucle), arrêts (stop, removeMovieClip, gotoAndPlay vers image ou étiquette :
     `loopLength`/`loopStart`), parties nommées dessinées à part (`PARTS` : boule de feu, carte, lettres du bandeau) ;
   - `VariantAlign` : ancrages des variantes recalés sur les images d'Igor ;
   - `PackSprites` : halo « overlay » de la torche retiré (`OVERLAY_GLOW`), lame de la scie retirée de son clip
     (`CUT_INNER`, dessinée à part en rotation) ;
   - clips très agrandis par le jeu exportés en haute résolution : table `tools/sprites-hd.txt` (« lib id zoom » ;
     diamant du niveau parfait `hammer_supa_item` = anims 1676 à ×4, scale(200) × fenêtre ×2 ; visage du fond de la poupée Guu
     = anims 2760 à ×10, couche à 519 % × fenêtre ×2, découpe des couches faite sur les images HD), `./export-hd.sh`
     (FFDec `-zoom`, après `export-frozen.sh`) → `build/swf-export/<lib>-hd` ; `PackSprites` (`HdSprites`) prend
     ces images et écrit `Clip.res` (texels par pixel Flash) dans le JSON, `Sprites` divise les régions par `res`.
     Seulement pour des clips sans couches, découpe ni lueur ;
   - export à 200 % d'anims et des variantes du joueur (vectoriels ; fenêtre ×2) : `./export-x2.sh` →
     `build/swf-export/anims-x2`, `anims-<v>-x2` ; `packSprites` les prend s'ils existent (propriété
     `hammerfest.libRes=2` : `Clip.res = 2` partout, `cutInner`/`cutLayers` convertissent texels ↔ pixels Flash) ;
     clip trop grand pour une page de 2048 une fois zoomé (nuages 814/815) gardé à 100 % (`PackSprites.oneX`) ;
     gfx à 200 % aussi (export FFDec ×2 de `export-gfx.sh` dans `gfx-x2-ffdec`, clips bitmap agrandis par IA :
     voir étape 8 ; `PackSprites.ONE_X` : fonds `hammer_bg`, obscurité et masques de transition gardés à 100 %) ;
     ending aussi (`./export-frozen.sh ending` exporte `ending-x2-ffdec`, clips bitmap agrandis par IA) ;
   - atlas à la demande (`Sprites(eager, lazy)`) : anims et gfx chargés au départ, variantes du joueur et ending au
     premier `has()`/`draw()` (pages lues dans un fil à part, textures créées dans `Sprites.update()`,
     libérées après 600 images sans usage) ; `GameView` : variante précédente du joueur pendant le chargement,
     première image chargée sans attendre (`syncLoad`), têtes de SoccerFest préchargées (`prefetch`) ;
   - pages d'atlas compressées en DXT5 (S3TC / BC3, toutes les cartes de PC, Mac et Linux) : `tools:compressSprites`
     (après `packSprites`, et avant `lwjgl3:jar` / `lwjgl3:run`) écrit `assets/sprites/<page>.zktx` (KTX 1.1 zippé,
     encodeur maison `hammerfest.render.Dxt5`, non versionnés, seules les pages modifiées recompressées, 179 pages en
     ≈ 30 s). `Sprites` lit le .zktx s'il existe (`ZktxTextureData` : dézippé hors du fil de rendu, envoyé tel quel
     par `glCompressedTexImage2D`), sinon le PNG ; carte sans S3TC : décompressé par le processeur. Le jar n'embarque
     que les .zktx (117 Mo contre 308 Mo de PNG). Mesures (Quadro P3200) : 4 fois moins de mémoire graphique (anims +
     gfx ≈ 210 Mo au lieu de 836), chargement d'anims + gfx 0,9 s au lieu de 2,0 s ; écart visible seulement au
     zoom (PSNR ≈ 47 dB sur une scène, bords un peu adoucis) ;
   - paquet Raspberry Pi 4 / 5 : les mêmes pages en ETC2 RGBA8 (format d'OpenGL ES 3, 16 octets par bloc comme DXT5,
     que les Pi ne gèrent pas), encodeur maison `hammerfest.render.Etc2` (modes individuel et différentiel d'ETC1,
     alpha EAC ; décodage identique à celui de la carte NVIDIA vérifié au bit près), `tools:compressSpritesEtc2` dans
     `tools/build/etc2/sprites/` (181 pages en ≈ 2 min 10 sur 11 fils), embarquées par `lwjgl3:piJar` ; fichiers
     .zktx communs (`Zktx`, format lu dans l'en-tête KTX). Écart moyen à l'image d'origine 1,0 à 2,0 contre 0,6 à 1,9
     pour DXT5, différence invisible à l'œil ;
   - couches animées des images figées des ennemis, des objets et des décors de script (`SwfLayout.enemyLayers`, `Clip.layers` ; décors lus dans les niveaux via la propriété `hammerfest.levels`) : clips qui
     jouent seuls à côté de parties fixes (étoiles des ennemis assommés, ailes du tzongre, éclats de la brioche
     dorée…), retirés de l'image à l'assemblage (`PackSprites.cutLayers`) et redessinés à leur image courante ;
     sous-clips des rayons arrêtés par script dont l'enfant boucle (scintillement des téléporteurs) ; leur 2e image donne
     `Placement.alt` (rayon allumé, `Sprites.altInnerLoop`), et `hammer_pod` (socles) a ses boucles en couches.
   - rayons d'arme (`SwfLayout.colorLayers`) : traits animés teintés en aplat (CXFORM lu par `readColor`), images
     vidées (`Clip.blankFrames`, sautées par PackSprites) et redessinées en couches teintées (`Placement.tintRgb`) ;
   - parties à la demande (`toggleLayers`, `Placement.part`) : balle de la fraise, morceaux o1/o2 du tas de la framboise ;
     parties dessinées à part non figées (`partClips` : yeux de la boule de feu, 60 images) ; ballon géant (« b » tourné) ;
   - décor e_mc p="0" dont l'image 1 fait play() : relancé (`Clip.playOnAttach`, levier des enfers qui s'allume).
   - sauts de script : gotoAndPlay(n) (`ActionGotoFrame` + Play : chute d'Igor 19 → 8, l'Animator suit ces sauts par
     `FrameSource.enterFrame`), gotoAndPlay(_currentframe - 1) (l'image précédente est rejouée : `extendSequence`,
     fonds spéciaux) ; rotation par script `_rotation ± k` (`Clip.spin` : yeux en spirale de la fraise assommée).
   - couches recouvertes (`Placement.covered`, partie fixe à une profondeur plus grande) : si moins de 15 % de la couche
     se voit dans l'image figée, elle y reste et n'est pas redessinée (`PackSprites.HIDDEN_LAYER` : plante du tuyau de
     Mario, cachée tant que le décor est arrêté) ; couches des sous-clips du joueur (`SwfLayout.playerLayers` :
     étoiles d'Igor assommé, larmes), aussi dans les variantes ; fonds spéciaux en boucle et en couches (orage).
   - modes de fusion (addition, superposition « overlay ») : FFDec les dessine en mode normal (halos et disques noirs).
     `SwfLayout.blendLayers` en fait des couches (`Placement.blend`), retirées des images par `cutLayers` et redessinées
     par le jeu : addition exacte (GL_SRC_ALPHA, GL_ONE), superposition approchée en deux passes (`render.BlendShader`) ;
     bouton posé en mode de fusion (éclair de `hammer_fx_death`) : clip d'une forme (`Clip.shapeId`) dessinée par
     `PackSprites.renderShape` (`ShapeRaster`). Concernés : éclats des bombes, mort d'un ennemi ou du joueur, explosion
     du boss, étincelles, flamme, portails, baleine, Tuberculoz, ampoule (objet 26), sphinx, sarcophage, levier,
     accessoires, laboratoire, fin du jeu. Déjà traités autrement : torche (`OVERLAY_GLOW`), lettre CRISTAL
     (`OVERLAY_DARKEN`). Non traités (pas de halo visible) : fond n° 13 (image HD sans l'élément), dalles 41/42.
   - cadres des images (`Clip.box`, `SwfLayout.frameBoxes`, depuis les formes vectorielles, sans le sous-clip) :
     tailles de collision. Entity.hitBound d'origine utilise _width / _height, la taille du dessin affiché ; le portage
     la calcule à chaque image (`SpriteLibrary.clipSize` : image de l'état + sous-clip à son image, déformé par
     sub._xscale…), à l'échelle et à la rotation de l'entité (`Animator.width/height` ; flamme de la boule de feu
     tournée avec sa direction). Sans images (tests) : anciennes tailles fixes (`baseWidth/baseHeight`). Tuberculoz
     garde ses rayons (getClose), les super-objets leur rayon.
   - cadre d'un clip : taille de l'image 1, sauf si FFDec l'a rognée seule (`SwfLayout.commonSize` : yeux de la boule
     de feu, 16x11 contre 25x23 pour les 59 autres, qui louchaient).
   - variantes du joueur seules : `./gradlew tools:packSprites -Plibs=none -Pvariants=all` (ou `-Pvariants=igor,sandy`).
   - audits des animations (original contre portage) : `node tools/audit/items-audit.js` (objets) et `node tools/audit/decors-audit.js` (décors), arguments dans l'en-tête des scripts.
   - audit des effets visuels (chaque appel `fxMan.*` de l'original contre `game.fx`/`particles`/`explosion`/`shine`/`dust`… du portage) : `node tools/audit/fx-audit.js original_sources/hammerfest-master/class/hammer core/src/main/java/hammerfest/sim build/check/audit-fx.md` (0 absent ; écarts justifiés listés dans le script).
6. Images de l'écran Commandes : `./tools/ui/pad-images.sh` (ImageMagick) → `assets/ui`.
7. Barre de vie de Tuberculoz : `./gradlew tools:bossBar` → `assets/images/bossbar/`, à 3 texels par pixel (socle, tube, liquide, reflets du
   clip `hammer_interf_boss_bar`, dessinés depuis les formes de `gfx.xml` par `ShapeRaster` : FFDec n'exporte que le
   clip assemblé, barre pleine ; aperçu à comparer à l'export dans `build/check/bossbar-preview.png`).
8. Fonds et dalles ×2 : `./gradlew tools:upscaleGfx` (après `tileSkins`) → `assets/images/hd/` (`UpscaleGfx`). Ces
   bitmaps JPEG sont à leur taille d'affichage dans le SWF (un export FFDec ×2 ne les rend pas plus nets) : agrandis
   par IA, waifu2x-ncnn-vulkan **20220728** (licence MIT, github.com/nihui/waifu2x-ncnn-vulkan) dans `.tools/waifu2x/`,
   modèle cunet, débruitage 2 (`-Pnoise=0..3`), **sur le processeur** (`-g -1`) : sur la carte graphique, Real-ESRGAN
   a fait planter Windows (pilote de la Quadro, erreur 0x116) ; la version 2025 de waifu2x plante en mode processeur,
   et les grandes images doivent être traitées d'un bloc (`-t 1000`). Fonds : images du clip `hammer_bg` recadrées
   sur leur partie visible (`images/hd/bg/<image>.png`, cadres dans `hd.json`, `data.HdImages` ; l'image 14 est
   vide dans le SWF), chargés à la demande par `LevelRenderer` (un par vue) ; dalles et embouts dans
   `images/hd/tiles/`, dessinés à demi-taille, chaque dalle agrandie avec son embout collé à droite puis redécoupée
   (seul, l'embout de 5 px prenait des bords différents), avec une marge de 8 px qui prolonge les pixels du bord
   (`UpscaleGfx.padEdges` : collé au bord de l'image, l'embout perdait son biseau et sortait en escalier) ; l'embout
   est agrandi précédé des colonnes 15 à 34 de sa dalle (fin du corps d'une plateforme de 2 cases), comme en jeu ;
   colonnes de pierre et barre du bas dans `images/hd/ui/`.
   Sans `images/hd`, le jeu reprend les images à 100 %.
   Sprites de gfx : 43 clips contiennent un bitmap (décors de script : statues, portes, lits, puits du premier
   niveau `hammer_accessories`, prison, Tuberculab…, détectés dans `gfx-frozen.xml`) ; `upscaleGfx` recopie l'export
   FFDec ×2 dans `build/swf-export/gfx-x2` en y remplaçant ces clips par leurs images à 100 % agrandies par waifu2x,
   puis `packSprites -Plibs=gfx` les assemble à 2 texels par pixel (25 pages au lieu de 9). De même pour ending
   (`prison_loop`, porte de l'ascenseur : ≈ 20 min ; 18 pages, chargées à la fin du jeu). Résultats gardés dans
   `build/upscale/<lib>-ai` : seuls les clips dont l'export à 100 % ou le débruitage change sont recalculés.
   Ordre complet : `./export-gfx.sh`, `./export-frozen.sh ending`, `tools:tileSkins`, `tools:upscaleGfx`,
   `tools:bossBar`, `tools:packSprites -Plibs=gfx,ending`.
   Décor `tuberculab` (gfx 340, laboratoire de la fin) : son image est dessinée sous sa porte animée
   (`PackSprites.OWN_IMAGE`, `Clip.ownImage`) ; avant, seule la porte s'affichait.

## Menus

Tous les menus se pilotent à la souris, au clavier et à la manette (`MenuScreen`, navigation commune) : flèches /
croix / stick = élément voisin (boutons, cases à cocher, curseurs, champs de texte ; bouclage haut / bas sans liste),
gauche / droite = règle le curseur choisi, Espace / Entrée / A = valide, Échap / B = retour ; sans élément dans la
direction, haut / bas et Page préc. / suiv. font défiler la liste (Frigo, Quêtes, Statistiques, récapitulatif) et
gauche / droite passent à la liste voisine ; liste d'un menu déroulant ouverte (Commandes) : navigation dans la liste.
Crochets des écrans : `onDirection` (titre : langue), `onConfirm` (titre : continuer), `onEnter` (Jouer : lancer),
`navigationRoot` (Commandes : liste ouverte), `focusOn` (menu principal : Jouer choisi à l'ouverture).

Écran titre → menu principal (souris, clavier, manette) : **Jouer** (mode, options débloquées par les quêtes, terrain
de SoccerFest), **Partie multi**, **Frigo**, **Quêtes** (76, validées automatiquement d'après le frigo), **Intro**,
**Statistiques**, **Profil** (nom de 3 à 16 caractères, obligatoire pour le multi), **Commandes**, **Options** (volumes
musique et bruitages, musique coupée, langue des textes du jeu fr/en/es, `save.AudioSettings` ; tremblements de
l'écran, `SaveData.screenShake` ; plein écran, `SaveData.fullscreen`, aussi touche F11 sur tous les écrans :
`HammerfestGame.setFullscreen`, plein écran exclusif à la résolution du bureau, retour à la fenêtre d'avant par
`Lwjgl3WindowControl`), **Quitter**. Langue
choisie aussi sur l'écran titre (`HammerfestGame.setLanguage` : données et quêtes rechargées). Menus du portage traduits
(`ui.Tr.t("texte français")`, table `data/lang/ui.json` en/es ; `TrTest` vérifie qu'aucun texte ne manque).
Récapitulatif en fin de partie (score, quêtes terminées, objets rangés au frigo en liste défilante ; score des joueurs
morts compris, `Game.allPlayers`). Frigo, Quêtes et Statistiques présentés comme les pages du site d'origine
(captures fournies le 03/12) : **Frigo** = texte d'explication, objets découverts, familles complétées, puis chaque
famille (bandeau « trouvés / total » ou « famille complète ! ») et ses objets découverts (icône, quantité réelle, en
couleur une fois débloquée, `ItemDef.unlockCount` : 10 par défaut) ; **Quêtes** = tableaux « quêtes en cours » et
« quêtes complétées » (nom, objets demandés en icônes avec quantité, effet) ; **Statistiques** = fiche du joueur
(nom et statistiques) puis deux colonnes défilantes, quêtes (complétées, en cours) et objets du réfrigérateur
(débloqués en icônes, « ? » sinon, dans l'ordre des familles). Icônes : clip de l'objet (`render.ItemIcon`), sauf
quand le site d'origine montrait un autre dessin : Alphabet Cristallin (objet 0, boules C, I, L), SVG fourni dans
`tools/items/0.svg`, converti par `./tools/items/item-icons.sh` (ImageMagick + librsvg) en `assets/images/items/0.png`
à 6 fois sa taille, pris par `ItemIcon` à la place du clip. Polices : Franklin Gothic Heavy (jeu),
Verdana du système (menus, parchemins), Satans (en-tête du tutoriel) ; celles de la partie (`GameView`) sont générées à
3 fois leur taille (`Fonts.load(…, oversample)`, échelle par `Fonts.setScale`) pour rester nettes dans la fenêtre
agrandie.

## Introduction

Entrée **Intro** du menu principal (`screen.IntroScreen`) : les deux animations d'origine à la suite, intro.swf
(Tuberculoz, les fraises, Bouli changé en bonhomme de neige, 36 s) jusqu'à son `_root.gotoAndStop(2)`, puis
introDesert.swf (marche dans le désert, 7 textes, 14 s). Échap / B / Back : retour au menu ; fin de l'intro, clic sur
la scène (bouton d'origine qui passait l'intro), A ou Start : partie en Apprentissage. Seuls les fichiers de l'intro
sont chargés (`assets/intro/*.json`, atlas `intro` en DXT5 par `Sprites.loadAtlas`), libérés en quittant l'écran.
- Données : `./export-intro.sh` (FFDec : formes à 200 % en PNG, XML des SWF, police Impact) puis
  `./gradlew tools:packIntro` (`tools.PackIntro`) : timelines de chaque clip (placements, matrices, couleurs, masques),
  formes dédoublonnées dans l'atlas `intro` (2 pages), formes morphées à leur état de départ (`ShapeRaster.morphStart`).
  Fond photo de la première scène (JPEG 420×325, que FFDec étire ×2, flou) : bitmap d'origine agrandi ×2 par
  waifu2x sur le processeur (`PackIntro.upscaledBitmaps`, résultat gardé dans `build/upscale/intro`).
- Lecteur : `intro.IntroPlayer` rejoue les timelines à 40 images/s avec les règles du lecteur Flash (scripts des
  images en file, parent avant enfants ; retour en arrière qui reconstruit la liste d'affichage ; propriétés posées
  par script qui ne suivent plus la timeline ; attachMovie / removeMovieClip). Le code ActionScript (scène principale
  `main()` par étapes, désert, petits scripts d'image) est porté à la main dans `intro.IntroScripts`.
- Rendu : matrices et transformations de couleur Flash (shader multiplicateur + ajout), masques `clipDepth` par
  stencil (tampon 8 bits demandé par `Lwjgl3Launcher`), textes du désert traduits (`Tr.t`) avec la police du jeu.
- Écart : introDesert.swf n'exporte pas le clip de fondu `bFade` (le désert d'origine s'ouvrait et se coupait net) ;
  le fondu au noir est rendu par `IntroScreen` comme dans le désert d'intro.swf. Test : `IntroPlayerTest`.

## Contrôles

- Clavier : Igor flèches + Espace/Ctrl (gauche ou droit)/Entrée (bombe), Sandy D/G/R/F + A ; P pause (aussi en ligne,
  pour les deux joueurs : `Net.PauseMsg`), C carte (aussi en ligne, pour les deux), M musique coupée (caractère tapé, suit AZERTY/QWERTY, sans message), D déguisement (solo), F tenue : FPS et « Performances » en haut à droite comme l'original (solo et en ligne ; à deux sur le poste, F est le bas de Sandy), Échap quitter. Les touches ne se règlent pas.
  Lettres (A, D, G, R, F, P, C) : touche marquée de cette lettre selon la disposition du clavier, comme Flash (AZERTY :
  bombe de Sandy sur A et non Q) ; libGDX donne la position QWERTY, `input.Keyboard` la corrige avec la disposition
  lue par GLFW (`glfwGetKeyName`, `lwjgl3.Lwjgl3KeyboardLayout`), relue à l'ouverture de chaque partie.
- Rendu séparé de la simulation : simulation à pas fixe (32 cycles/s), rendu à la fréquence de l'écran (synchronisation
  verticale, et plafond à la fréquence de l'écran lue au lancement : le pilote peut ignorer la synchronisation), positions interpolées entre les deux derniers cycles (`RenderFrame.interpolate`, `attach` ;
  en ligne, le personnage prédit est lissé de même).
- Manettes (`gdx-controllers`, `input/Gamepads`) converties en `InputFrame`. Fixes : croix/stick gauche = déplacement,
  Menu/Options = pause. Réglables (disposition par défaut) : A/Croix = saut, X/Carré = bombe, Y/Triangle = bombe vers
  le haut, B/Rond = carte, RB/R1 = bombe, LB/L1 = bombe vers le haut, LT/L2, RT/R2, clics des sticks et View/Create =
  rien. LT/RT sont lus comme axes (Jamepad, seuil 0,5). Menus : A valide, B/View/capture revient, Start lance.
- **Écran Commandes** (`ControlsScreen`, réglages `save.ControlSettings`) : manette d'Igor et de Sandy par menu
  déroulant (échange si l'autre l'avait, « aucune » = clavier) ; toucher l'un des deux affiche son réglage ; dessin
  de la manette (Xbox / DualSense, `tools/ui/pad-images.sh`) entouré d'un menu déroulant par bouton réglable (11 :
  4 de droite, gâchettes hautes et basses, clics des sticks, View/Create ; Sauter, Bombe, Bombe en haut, Carte, Pause,
  Relancer le niveau (0.2.22, comme la touche 7, aucun bouton par défaut, valeur 7), Quitter la partie (0.2.18, comme Échap : `GameScreen.finish`, en ligne `OnlineClientScreen.leave` ; aucun bouton par
  défaut, valeur 6 dans save.json, après Aucune = 5) ou Aucune ; plusieurs boutons peuvent avoir la même action, avertissement si saut ou bombe n'a aucun bouton), icône
  qui s'allume et nom du bouton à l'appui ; vibrations (activation, intensité : explosion proche, vie perdue, boss
  touché, `screen/Rumble`) et zone morte du stick. Les anciens réglages à 4 boutons sont complétés au chargement.
- **Menus à la manette, direction tenue (0.2.18)** : une direction déjà tenue à l'ouverture d'un écran est ignorée
  jusqu'à son relâchement (`MenuScreen.heldAtOpen`) ; avant, l'écran titre reconstruit après un changement de langue
  reprenait la direction tenue comme un nouvel appui et passait d'une langue à l'autre en rafale.
- En solo, toutes les manettes jouent Igor ; à deux sur le poste, chacun sa manette. En ligne, le joueur qui rejoint
  joue Sandy avec le réglage d'Igor de son poste, ce que rappelle un libellé du réglage d'Igor dans l'écran Commandes.

## Fonctionnalités portées

- **Niveaux et données** : 17 sets décodés (`tools/PersistCodec`), rendu des niveaux (fond `hammer_bg`, dalles, colonnes, ombres sous les dalles (sauf Apprentissage),
  défilement entre deux niveaux (`Game.scrollCpt`, 40 cycles, partie verrouillée, script du
  nouveau niveau lu une 1re fois avant : dalles masquées, décors ; à la sortie par le bas de l'écran, pas aux
  téléporteurs, portes ni parapluies), changements de dimension (`Game.switchDimension` : défilement horizontal du
  côté du portail pris, ou fondu si l'on arrive au départ du niveau, `Game.scrollKind` ; joueurs placés au portail
  d'arrivée à la fin, `onRestore` ; vortex ouvert par script : joueurs aspirés et rétrécis avant, `Game.nextLink`),
  champs/rayons, téléporteurs allumés près du joueur : `Player.showTeleporters`, `RenderFrame.teleportersOn`), scripts de niveau (`sim/ScriptEngine` : tous les déclencheurs, actions et codes 0-15),
  décors animés, obscurité et halos (joueur, bougie, torches), inversion de l'écran (objets 30 / 31, `GameView` : seule
  la zone de jeu est retournée, barre du bas et bandeau restent droits et en bas, alors que l'original retournait tout
  le clip du jeu ; textes accrochés aux entités, ordre du niveau parfait, points, PARFAIT, placés par `viewX`/`viewY`),
  miroir, niveaux visités.
- **Joueur** : déplacement, sauts, bombes et armes (classique, noire, bleue, verte, rouge, répulsive, tirs), coup de
  pied, bouclier, vies, lettres EXTEND, objets spéciaux (118 effets, `SpecialManager`) et à score, super-objets,
  déguisements (D), collier de Poils de Chourou, écharpe aux couleurs de l'arme (cadenas sans arme), Sandy.
- **Ennemis** : tous ceux de l'Aventure et des dimensions (fruits, lance, volants, framboise, wallwalkers : blob et
  scie), hurry up (colère puis boule de feu par joueur), boss Chauve-souris et Tuberculoz (barre de vie
  d'origine à gauche, éclair du tube à chaque coup), fin du jeu (prison, ascenseur).
  Écart voulu avec l'original (0.2.20) : le litchi qui perd sa carapace garde son rang dans l'ordre du niveau
  parfait et ne compte pas comme un ennemi de plus (`Game.replaceBad`) ; dans l'original, casser une carapace
  empêchait toujours le super-objet. Les deux petits abricots restent de nouveaux ennemis, à tuer en dernier.
- **Portails et dimensions** : adventure, deepnight, hiko, ayame, hk ; portails flottants, vortex animés.
- **Modes** : Aventure, Apprentissage, Time Attack (seul et à deux), multi coopératif, SoccerFest, Tubercourse ; options
  (miroir, cauchemar, ninjutsu, explosifs instables, partage de vies, contrôle du ballon, tornade).
- **Interface** : bandeau d'origine (lettres ramassées, chapeaux de vie et « + », score, niveau), second bandeau
  (niveau, joueurs ; en ligne : joueur connecté, ping avec l'autre joueur (`PingMeter` : ping intégré de KryoNet,
  une mesure par seconde, vert / orange / rouge) et comment quitter) ; menus aux mêmes proportions que la fenêtre de
  jeu (`Ui.HEIGHT` = 816, fond posé en bas, sans bandes noires), parchemin des messages, nom de la contrée,
  alertes (« VITE ! », boss…), carte (C), pause avec aide, musique et bruitages, particules ; effets d'origine
  (`FxPlayer` : échelle, rotation, alpha, fusion overlay ; reflet `shine`, poussière `dust`, gouttes de pluie),
  flèche « niveau suivant » (`Game.exitArrow`), flèche d'entrée (5 rebonds), pointeur du tutoriel, messages « Clé
  requise » / « Utilise », clips collés aux entités (`Entity.stick` : position élastique calculée par la
  simulation, `RenderFrame.stickers`) : malédictions du joueur (clip « curse » à 70 %, `Player.curse`, objets 22, 88,
  90, 91, 95, 114), nuage de la poupée Guu (sa pluie : entités `RainDrop`, portage de Particle PARTICLE_RAIN, dessinées
  avec les ennemis ; chaque goutte reçue sans bouclier rapetisse le joueur de 1 %, mort à 60 %), provocation de l'ananas ; lueur du bonbon fantôme (objet 86,
  `Entity.glow`, `RenderFrame.glows` : silhouette teintée décalée d'1 px dans 4 directions, `GameView.drawGlow`) ; nuages du talisman scorpide ; points gagnés (clip popScore : couleur
  et contour du joueur), nom de l'objet ramassé qui s'efface (≈ 300 cycles), « PARFAIT » et « VITE ! » (glissière,
  maintien de timer / 0,8 images à 40 images/s, `GameView.slideFrame`) ; tremblement figé en pause.
- **Entraînement** (0.2.21, absent de l'original) : touche 7 (ou bouton de manette réglable, 0.2.22), relance le niveau en cours (`Game.restartLevel`). État
  retenu au début de chaque niveau (`Game.saveLevelStart`, `Player.saveLevelStart`) : vies, lettres CRISTAL, score,
  bonus permanents, objets ramassés, tirage des objets. Le hasard reprend comme à l'entrée (`SimRandom`) : mêmes sens
  de départ des ennemis, mêmes objets. En local seulement, hors Time Attack, Tubercourse et SoccerFest.
  Test : `RestartLevelTest`.
- **Frigo, quêtes, statistiques** : `Profile.applyResult` en fin de partie (Apprentissage exclu).
- **Mode aquatique** (variable dynamique `AQUA`, posée par **aucun** niveau d'origine : prévu par Motion Twin mais
  jamais activé ; porté le 03/12 pour plus tard, inactif) : chute ralentie (×0,3), glisse, 3 sauts dans l'eau, bulles
  derrière les entités qui bougent, oxygène du joueur (-0,1 par cycle, noyade à 0, remis à 100 seulement à la
  résurrection, `Player.oxygen`) affiché par la jauge rouge du GameManager (clip `lifeBar` redessiné d'après ses
  formes, `Game.progress`, `GameView.drawProgress`), ondulation de l'écran (`Game.aquaTimer`, `GameView.aquaWave`)
  et voile bleu à 20 % sur le niveau (`GameView.drawWaterTint` : le `setColorHex(20, WATER_COLOR)` resté en
  commentaire dans `GameMode.main`). Test : `AquaTest`.

## Multijoueur en ligne

- Paquet `hammerfest.net` (KryoNet 2.22.0-RC1) : `JoinRequest`, `JoinResponse`, `StartGame`, `InputMsg`, `Leave`,
  `RenderFrame`.
- Découverte LAN (`LanDiscovery`, UDP 54556) ; par Internet, saisie de l'adresse de l'hôte. Demande de connexion avec
  nom : l'hôte accepte ou refuse ; refus automatique si la partie est pleine ou la version différente.
- Salon de l'hôte, une fois le joueur accepté : mode à deux (multi coopératif, SoccerFest, Time Attack à deux) et
  mêmes options que l'écran Jouer (`ModeOptionsTable` partagé : partage de vies, miroir, cauchemar, terrain et
  contrôle du ballon de SoccerFest), selon les déblocages de l'hôte.
- UPnP (`UpnpPortService`, weupnp) : redirection TCP + UDP avec bail d'1 h renouvelé, supprimée à la fermeture ; l'IP
  externe s'affiche chez l'hôte. Sans UPnP : réseau local, ou port ouvert à la main.
- Hôte qui fait foi : le client envoie ses touches à chaque cycle, l'hôte un instantané tous les 2 cycles (TCP).
  Entre deux instantanés, le client interpole les positions, mais aussi l'image des animations et l'horloge des
  clips qui jouent seuls (`RenderFrame.interpolate` : les images sautées sont retrouvées), et joue les effets et
  particules au fil du temps, un cycle par 1/32 s (`GameView.tickVisual`, `OnlineClientScreen.tickVisual`).
  Le client **prédit son personnage** (`sim/MovePredictor` : simulation réduite au niveau, recalée sur
  l'état envoyé par l'hôte au dernier tick de touches reçu, touches suivantes rejouées ; glace et eau comprises).
  Bulles de bouclier, glaçons des ennemis gelés et icônes ninja portent l'identifiant de leur entité
  (`RenderFrame.shieldIds`, `iceIds`, `ninjaIds`) et suivent sa position interpolée ou prédite (`RenderFrame.follow`).
- Fin de partie : le client range les objets ramassés dans son frigo, ses stats et quêtes sont mises à jour.
- Testé : local, deux postes du même réseau, Internet avec UPnP (légère latence avant la prédiction).
- **Coop en ligne à 4 (0.3.0, branche multi-4-joueur)** : l'hôte (Igor) accepte jusqu'à 3 invités
  (`HostSession.setCapacity`), numérotés dans leur ordre d'arrivée : Sandy, Igorette, Sandette ; renumérotés sans
  trou au lancement (`HostSession.beginGame`), plus d'arrivée ensuite (« Partie déjà lancée »). À plus d'un invité,
  seul le Multi coopératif se lance (SoccerFest et Time Attack restent à deux). L'hôte attribue le joueur par la
  connexion (`InputMsg.pid` réécrit) et envoie à chaque invité son `StartGame.clientPid` et son `ackTick`.
  Apparition : Igor en colonne 5, Sandy en 14, Igorette en 7 et Sandette en 12 (0.3.1 : plus superposés) ; chacun la moitié des vies ; partage de vies
  pris au joueur qui en a le plus (`Player.killPlayer`), fin de partie quand l'équipe n'en a plus (sans partage :
  au premier joueur sans vie, comme l'original). Seconde barre de score sous le document (`GameView.scoreBars`)
  pour Igorette et Sandette, à la place du second bandeau (noms, ping), sans réduire la vue du jeu ; à deux,
  le bandeau affiche chez l'hôte les noms des invités et le ping le plus long.
- **Igorette** : chapeau 7 du SWF (`Data.HEAD_IGORETTE`, cône doré à fleur, jamais utilisé par l'original) sur le
  corps d'Igor. **Sandette** : chapeau de Sandy et fleur d'Igorette (`HEAD_SANDETTE` = 13, propre au portage) :
  `PlayerVariants.addFlower` copie la fleur seule de la forme 423 (tracés d'après le premier changement de styles) en
  forme 9001 et la place dans l'image 10 du clip des chapeaux (429). 12 atlas en plus (6 par personnage), chargés
  à la demande comme les autres variantes. 0.3.1 : Igorette au corps rose moyen (`PlayerVariants.rosy` : blancs et
  gris clairs des formes du joueur, hors clip des chapeaux), capuche de Sandette bleu très clair (`lightBlue` :
  rouges de la forme 426 passés à la teinte 195°, éclaircis) ; teintes choisies après le test en ligne.
- **Améliorations après le test à 3 (0.3.1)** :
  - Retour d'un invité parti (coupure ou Échap) dans la partie lancée : l'hôte garde l'identifiant de sa sauvegarde
    (`HostSession.gone`) et l'accepte d'office sur le même personnage (`NetEvent.REJOINED`, ancienne connexion
    fermée si la coupure n'était pas encore vue) ; `GameScreen` lui renvoie `StartGame`, remet ses touches et ses
    ticks à zéro, envoie la grille complète et la pause. Chez l'invité, sur « Connexion perdue », `JoinScreen`
    retente vers le même hôte toutes les 3 s pendant 1 min.
  - Vies en ligne : chapeau de chaque personnage (`assets/images/lives`, `tools:lifeIcons` depuis le clip 429 :
    capuche de Sandy, et clip figé d'Igorette et de Sandette exporté à 200 % par `export-variants.sh`), centré sur
    le cône d'origine, Igor garde `hammer_interf_life`.
  - Noms des joueurs (`StartGame.playerNames`, protocole 12) au-dessus des personnages pendant les 8 premières
    secondes de la partie (cycles de l'hôte), empilés si deux personnages se touchent, puis fondu.

## Restes à faire

- **À tester** : écran Commandes et navigation dans les menus avec une vraie manette Xbox
  (gâchettes LT/RT et vibrations comprises). DualSense validée (0.2.18). Validés le 09/12 : jeu en ligne avec des joueurs
  distants, variantes « sans arme » et têtes de SoccerFest, navigation des menus au clavier. Validé le 16/12 : ping affiché en ligne.
- **Fin de portage** : retirer les touches 1 (saut de niveau), 2 (vie en plus), 3 (lettre CRISTAL au hasard), 5 (lettre CRISTAL dans l'ordre), 6 (bouclier de 2 minutes) et 4
  (ordre d'élimination du niveau parfait) des tests manuels.
- **Raspberry Pi 4 / 5, paquet de test (09/12)** : `Hammerfest-<version>-raspberrypi-arm64.tar.gz` (système 64 bits)
  et `-arm32.tar.gz` (32 bits, image RetroPie classique), publiés par la CI (job `raspberrypi` sous Linux :
  `lwjgl3:piJar` puis `package-raspberrypi.sh`, pages ETC2 en cache). Contenu : jar à pages ETC2, Java 17 Temurin
  ARM, `hammerfest.sh` (fichiers de `lwjgl3/raspberrypi/`) qui vérifie que le Java correspond au système
  (`getconf LONG_BIT`), rejoint l'affichage X déjà lancé (bureau, X11 ou Xwayland, détecté par `/tmp/.X<n>-lock`
  d'un processus vivant, 0.2.17) sinon démarre X par `xinit` sur le premier numéro libre (sinon indique
  `sudo apt install xserver-xorg xinit`), lance `--gles --borderless --fullscreen` (`--fenetre` pour le bureau ; `--borderless` : plein écran en fenêtre
  sans bords de la taille de l'écran, le plein écran exclusif restant noir sur Pi 4, 0.3.2) et écrit
  `hammerfest.log`. OpenGL ES : réglage `GLEmulation.ANGLE_GLES20` de libGDX, contexte EGL de Mesa ; jar Pi
  seulement (configuration `piOnly` de `lwjgl3/build.gradle`) : `lwjgl-opengles` + natives ARM, `lwjgl-egl` (sans
  lui GLES passe par la classe GL d'OpenGL bureau et plante), `Lwjgl3GLES20` de `gdx-lwjgl3-angle` sans son
  chargeur ANGLE ni ses bibliothèques. Vérifié sous Docker (ARM 64 et 32 émulés, Debian bookworm, Xvfb + Mesa
  llvmpipe OpenGL ES 3.2) : paquets construits sous Linux, Java ARM, mauvais paquet détecté, partie lancée en
  fenêtre et plein écran, ETC2 gardé compressé. Ligne `[Textures] pages d'atlas ETC2` du journal : compressées par la carte
  ou décompressées par le processeur. **Validé sur un vrai Raspberry Pi 5, 2 Go (vidéo du 17/12, version 0.2.16)** :
  menus, niveaux 0 à 2 et défilement fluides, images complètes, plein écran. **Reste à tester** : version 0.2.17 ou
  plus (bureau déjà lancé), boss, séquence CRISTAL et fin du jeu, partie longue (mémoire, ligne `[Textures]` du
  journal), images par seconde (touche F), Pi 4, démarrage d'X depuis la console, RetroPie. Mémoire (Pi 4 1 Go juste, 2 Go conseillé : pages ETC2 anims + gfx ≈ 210 Mo, ending
  ≈ 70 Mo, plus Java). Ensuite : fonds et dalles HD non compressés à réduire si la mémoire manque.
- **Entrée RetroPie (0.2.18)** : `install-retropie.sh` du paquet (`lwjgl3/raspberrypi/`), lancé par l'utilisateur pi
  sans sudo : `~/RetroPie/roms/ports/Hammerfest.sh` qui passe par `runcommand` (`/opt/retropie/configs/ports/
  hammerfest/emulators.cfg`, comme les ports de RetroPie ; lancement direct si runcommand manque), entrée de la
  liste de jeux (`gamelist.xml` du dossier des jeux s'il existe, sinon `~/.emulationstation/gamelists/ports/`,
  autres jeux gardés, ancienne entrée remplacée) avec description et logo du titre (`hammerfest.png` du paquet =
  `mainTitle.png`) ; propose `sudo apt install xserver-xorg xinit` si X manque (`--oui` sans question) ;
  `--desinstaller` retire tout sauf le dossier du jeu. Vérifié sous Docker (RetroPie simulé, runcommand imité, chemin
  avec espace, liste existante ou `<gameList />`, XML validé par xmllint) ; à confirmer sur un vrai RetroPie.
  Recalbox : pas de `.sh` dans ses Ports ni de X, non géré pour l'instant.
- **Pi 2 / 3 non gérés** : VideoCore IV sans ETC2 (ETC1 sans transparence : deux textures + shader, ou RGBA4444
  ×1), textures dans la réserve CMA (256 Mo par défaut, 384-512 Mo au plus) alors que le jeu en demande ≈ 840 Mo
  en RGBA.

## Vérification

- Comparer avec le jeu original (vidéos de référence, Ruffle sur `swf/game.swf`) : tutoriel, premiers niveaux, objets
  et frigo.
- Menus : partie, objets ramassés, mort → frigo et stats à jour ; quête validée en complétant ses objets.
- Multi : nom de l'hôte dans la liste, accepter / refuser, redirection UPnP visible dans la box puis supprimée à la
  fermeture.
