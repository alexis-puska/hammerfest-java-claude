#!/usr/bin/env bash
# Exporte en haute résolution (FFDec -zoom) les clips listés dans tools/sprites-hd.txt : ceux que le jeu affiche
# très agrandis (diamant du niveau parfait). Images dans build/swf-export/<lib>-hd ; PackSprites les prend à la place
# de l'export à 100 % et note le zoom dans assets/sprites/<lib>.json (Clip.res).
#
# Usage, depuis la racine du projet, après ./export-frozen.sh <lib> (qui crée le SWF figé) :
#   ./export-hd.sh                 -> tous les clips de la table
#   ./export-hd.sh anims           -> seulement ceux de anims
# Puis : ./gradlew tools:packSprites -Plibs=anims
set -e
cd "$(dirname "$0")"
FFDEC="java -jar .tools/ffdec/ffdec-cli.jar"
TABLE=tools/sprites-hd.txt
OUT=build/swf-export
ONLY="$1"

# couples « lib zoom » distincts : un export FFDec par couple
sed 's/#.*//' "$TABLE" | awk 'NF >= 3 { print $1, $3 }' | sort -u | while read -r LIB ZOOM; do
  [ -n "$ONLY" ] && [ "$LIB" != "$ONLY" ] && continue
  IDS=$(sed 's/#.*//' "$TABLE" | awk -v l="$LIB" -v z="$ZOOM" 'NF >= 3 && $1 == l && $3 == z { print $2 }' | paste -sd, -)
  SWF="$OUT/_$LIB-frozen.swf"
  if [ ! -f "$SWF" ]; then
    echo "$SWF absent : lancer d'abord ./export-frozen.sh $LIB" >&2
    exit 1
  fi
  TMP="$OUT/$LIB-hd-partiel"
  echo "=== $LIB : sprites $IDS à ${ZOOM}x -> $OUT/$LIB-hd ==="
  rm -rf "$TMP"
  mkdir -p "$OUT/$LIB-hd"
  $FFDEC -zoom "$ZOOM" -selectid "$IDS" -format sprite:png -export sprite "$TMP" "$SWF" > /dev/null
  for d in "$TMP"/DefineSprite_*; do
    [ -d "$d" ] || continue
    rm -rf "$OUT/$LIB-hd/$(basename "$d")"
    cp -r "$d" "$OUT/$LIB-hd/"
    echo "  $(basename "$d") : $(ls "$d" | wc -l) images, $(file -b "$d/1.png" 2>/dev/null | cut -d, -f2)"
  done
  rm -rf "$TMP"
done
echo "Terminé : lancer ./gradlew tools:packSprites -Plibs=<lib>"
