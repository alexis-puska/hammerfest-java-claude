#!/usr/bin/env bash
# Exporte ce qu'il faut pour rejouer l'introduction du jeu (intro.swf puis introDesert.swf) :
#   - chaque forme vectorielle à 200 % en PNG (le portage rejoue les timelines et le code de l'intro, il assemble
#     lui-même les formes : pas besoin d'exporter les images des clips) ;
#   - la police des textes du désert (id 126 d'introDesert.swf, Impact, glyphes embarqués) en TTF ;
#   - l'XML des deux SWF (contrôle).
#
# Usage, depuis la racine du projet : ./export-intro.sh
# Puis : ./gradlew tools:packIntro
set -e
cd "$(dirname "$0")"
FFDEC="java -jar .tools/ffdec/ffdec-cli.jar"
SRC=original_sources/hammerfest-master/swf
OUT=build/swf-export/intro
rm -rf "$OUT"
mkdir -p "$OUT"
for SWF in intro introDesert; do
  echo "=== $SWF : formes à 200 % -> $OUT/$SWF"
  $FFDEC -zoom 2 -format shape:png -export shape "$OUT/$SWF" "$SRC/$SWF.swf" > /dev/null
  echo "=== $SWF : XML -> $OUT/$SWF.xml"
  $FFDEC -swf2xml "$SRC/$SWF.swf" "$OUT/$SWF.xml" > /dev/null
done
echo "=== police des textes -> $OUT/fonts"
$FFDEC -selectid 126 -format font:ttf -export font "$OUT/fonts" "$SRC/introDesert.swf" > /dev/null
echo "Formes : $(find "$OUT" -name '*.png' | wc -l) PNG ; polices : $(find "$OUT/fonts" -name '*.ttf' | wc -l)"
echo "Terminé : lancer ./gradlew tools:packIntro"
