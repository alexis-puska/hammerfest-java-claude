#!/usr/bin/env bash
# Réexporte les images d'une bibliothèque de sprites depuis son XML figé (voir FreezeNested).
#
# Usage, depuis la racine du projet (après ./gradlew tools:freezeNested) :
#   ./export-frozen.sh anims                       -> toutes les images de anims
#   ./export-frozen.sh anims 1755 1758 1792        -> seulement ces sprites (ici : la fraise), à 100 et 200 %,
#                                                     bien plus rapide
#   ./export-frozen.sh ending
# Puis : ./gradlew tools:packSprites   (ou -Plibs=<lib> pour n'assembler que cette bibliothèque)
# Pour gfx, utiliser ./export-gfx.sh (qui exporte aussi les polices).
set -e
cd "$(dirname "$0")"
FFDEC="java -jar .tools/ffdec/ffdec-cli.jar"
LIB="$1"
if [ -z "$LIB" ]; then
  echo "Usage : ./export-frozen.sh <anims|ending> [identifiants de sprites…]" >&2
  exit 2
fi
shift
OUT=build/swf-export
XML="$OUT/$LIB-frozen.xml"
SWF="$OUT/_$LIB-frozen.swf"
if [ ! -f "$XML" ]; then
  echo "$XML absent : lancer d'abord ./gradlew tools:freezeNested" >&2
  exit 1
fi

echo "=== $XML -> $SWF ==="
$FFDEC -xml2swf "$XML" "$SWF"

if [ $# -eq 0 ]; then
  echo "=== export de toutes les images -> $OUT/$LIB ==="
  $FFDEC -format sprite:png -export sprite "$OUT/$LIB" "$SWF" > /dev/null
  if [ "$LIB" = ending ]; then
    # export à 200 % : tools:upscaleGfx y remplace les clips bitmap (agrandis par IA) -> $OUT/ending-x2
    echo "=== export à 200 % -> $OUT/$LIB-x2-ffdec ==="
    rm -rf "$OUT/$LIB-x2-ffdec"
    $FFDEC -zoom 2 -format sprite:png -export sprite "$OUT/$LIB-x2-ffdec" "$SWF" > /dev/null
  fi
else
  IDS=$(IFS=,; echo "$*")
  # réexporte ces sprites dans le dossier $1 (options FFDec : $2…), à la place des anciens (leurs images sont supprimées)
  partiel() {
    local dest="$1" tmp="$1-partiel"
    shift
    echo "=== export des sprites $IDS -> $dest ==="
    rm -rf "$tmp"
    $FFDEC "$@" -selectid "$IDS" -format sprite:png -export sprite "$tmp" "$SWF" > /dev/null
    for d in "$tmp"/DefineSprite_*; do
      [ -d "$d" ] || continue
      rm -rf "$dest/$(basename "$d")"
      cp -r "$d" "$dest/"
      echo "  $(basename "$d") : $(ls "$d" | wc -l) images"
    done
    rm -rf "$tmp"
  }
  partiel "$OUT/$LIB"
  # images à 200 % d'anims, prises par packSprites quand elles existent (export-x2.sh)
  if [ "$LIB" = anims ] && [ -d "$OUT/anims-x2" ]; then partiel "$OUT/anims-x2" -zoom 2; fi
fi
echo "Terminé : lancer ./gradlew tools:packSprites -Plibs=$LIB"
