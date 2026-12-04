#!/usr/bin/env bash
# Icônes d'objets des écrans de menu (Frigo, Quêtes, Statistiques, récapitulatif) qui diffèrent du clip du SWF :
# dessins du site d'origine en SVG, tools/items/<id>.svg (id de données : 0 = Alphabet Cristallin), rendus à 6 fois
# leur taille (192 px de large pour une icône de 32) par ImageMagick avec librsvg (le moteur interne MSVG ne dessine
# pas les symboles ni les dégradés). ItemIcon prend assets/images/items/<id>.png à la place du clip quand il existe.
# Usage, depuis la racine du projet : ./tools/items/item-icons.sh   -> assets/images/items/<id>.png
set -e
cd "$(dirname "$0")/../.."
OUT=assets/images/items
mkdir -p "$OUT"
for svg in tools/items/*.svg; do
  id=$(basename "$svg" .svg)
  magick -background none -density 576 "RSVG:$svg" -depth 8 "PNG32:$OUT/$id.png"
  echo "$OUT/$id.png : $(magick identify -format '%wx%h' "$OUT/$id.png")"
done
