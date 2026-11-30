#!/usr/bin/env bash
# Exporte à 200 % (FFDec -zoom 2) les images d'anims et des 54 variantes du joueur, depuis les SWF figés déjà
# produits par export-frozen.sh et export-variants.sh. Leurs formes sont vectorielles : l'export ×2 a du vrai détail
# dans la fenêtre ×2. Images dans build/swf-export/anims-x2 et anims-<variante>-x2 (les exports à 100 % restent :
# ils servent à vérifier les cadres). Compter une à deux heures.
#
# Usage, depuis la racine du projet :
#   ./export-x2.sh                 -> anims puis toutes les variantes
#   ./export-x2.sh igor sandy      -> seulement ces variantes
# Puis : ./gradlew tools:packSprites   (prend les dossiers -x2 quand ils existent)
set -e
cd "$(dirname "$0")"
FFDEC="java -jar .tools/ffdec/ffdec-cli.jar"
OUT=build/swf-export
# sprites du joueur exportés pour les variantes (comme export-variants.sh)
IDS=497,508,516,530,544,547,554,568,593,636,686,701,716,740,742,744,757,766,776,782,802,804,805

if [ $# -eq 0 ]; then
  [ -f "$OUT/_anims-frozen.swf" ] || { echo "$OUT/_anims-frozen.swf absent : lancer d'abord ./export-frozen.sh anims" >&2; exit 1; }
  echo "=== anims x2 ==="
  rm -rf "$OUT/anims-x2"
  $FFDEC -zoom 2 -format sprite:png -export sprite "$OUT/anims-x2" "$OUT/_anims-frozen.swf" > /dev/null
  VARIANTS=$(for s in "$OUT"/_anims-*.swf; do v=$(basename "$s" .swf); v=${v#_anims-}; [ "$v" = frozen ] || echo "$v"; done)
else
  VARIANTS="$*"
fi
for v in $VARIANTS; do
  echo "=== $v x2 ==="
  rm -rf "$OUT/anims-$v-x2"
  $FFDEC -zoom 2 -selectid $IDS -format sprite:png -export sprite "$OUT/anims-$v-x2" "$OUT/_anims-$v.swf" > /dev/null
done
date > "$OUT/x2-done.txt"
echo "Terminé : lancer ./gradlew tools:packSprites"
