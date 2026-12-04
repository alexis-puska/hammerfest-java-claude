#!/usr/bin/env bash
# Recrée depuis zéro build/swf-export (export FFDec des SWF d'origine) et build/upscale (cache waifu2x), par exemple
# après avoir archivé le projet sans son dossier build/. Enchaîne les étapes du README « Retravailler les sprites » :
# compter 3 à 4 heures (variantes du joueur et export à 200 % surtout) et environ 4,5 Go d'espace disque.
#
# Inutile pour compiler, jouer ou distribuer : les atlas finis sont versionnés dans assets/. Certaines étapes
# réécrivent des fichiers versionnés (polices, dalles, images/hd, intro) : ils doivent sortir identiques, le
# `git status` de la fin le vérifie.
#
# Usage, dans Git Bash depuis la racine du projet (après ./install-tools.sh) :
#   ./rebuild-exports.sh           -> toutes les étapes
#   ./rebuild-exports.sh 6         -> reprendre à l'étape 6 (après une interruption)
#   ./rebuild-exports.sh 1 --pack  -> et à la fin réassembler les atlas (tools:packSprites, tools:bossBar)
set -e
cd "$(dirname "$0")"
FROM=${1:-1}
PACK=0
[ "$2" = --pack ] && PACK=1
if [ ! -f .tools/ffdec/ffdec-cli.jar ] || [ ! -f .tools/waifu2x/waifu2x-ncnn-vulkan.exe ]; then
  echo "Outils absents de .tools/ : lancer d'abord ./install-tools.sh" >&2
  exit 1
fi
FFDEC="java -jar .tools/ffdec/ffdec-cli.jar"
SRC=original_sources/hammerfest-master/swf
OUT=build/swf-export
mkdir -p "$OUT"
START=$(date +%s)

# step <n> <titre> : vrai si l'étape n est à faire
step() {
  [ "$1" -ge "$FROM" ] || return 1
  echo
  echo "##### [$(date +%H:%M)] étape $1/9 : $2"
}

if step 1 "XML des SWF (anims, gfx, ending)"; then
  for lib in anims gfx ending; do
    $FFDEC -swf2xml "$SRC/_$lib.swf" "$OUT/$lib.xml"
  done
fi
if step 2 "clips figés (tools:freezeNested)"; then
  ./gradlew tools:freezeNested
fi
if step 3 "images des sprites, à 100 % et 200 % pour gfx et ending, polices"; then
  ./export-frozen.sh anims
  ./export-frozen.sh ending
  ./export-gfx.sh
fi
if step 4 "sprites en haute résolution (tools/sprites-hd.txt)"; then
  ./export-hd.sh
fi
if step 5 "variantes du joueur (environ 1 h)"; then
  ./gradlew tools:playerVariants
  ./export-variants.sh
fi
if step 6 "anims et variantes à 200 % (1 à 2 h)"; then
  ./export-x2.sh
fi
if step 7 "sons"; then
  $FFDEC -format sound:mp3_wav -export sound "$OUT/sounds" "$SRC/_sounds.swf" > /dev/null
fi
if step 8 "dalles, fonds et décors agrandis par IA (waifu2x sur le processeur)"; then
  ./gradlew tools:tileSkins tools:upscaleGfx
fi
if step 9 "introduction"; then
  ./export-intro.sh
  ./gradlew tools:packIntro
fi
if [ $PACK = 1 ]; then
  echo
  echo "##### [$(date +%H:%M)] atlas (tools:packSprites, environ 25 min) et barre de vie du boss"
  ./gradlew tools:packSprites tools:bossBar
fi

echo
echo "Terminé en $(( ($(date +%s) - START) / 60 )) min. Fichiers versionnés modifiés (rien attendu) :"
git status --short
