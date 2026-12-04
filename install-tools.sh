#!/usr/bin/env bash
# Installe dans .tools/ les outils externes de la chaîne des sprites (non versionnés, voir README « Retravailler les
# sprites ») :
#   - JPEXS FFDec 26.3.0 (export des SWF, GPL v3)              -> .tools/ffdec/ffdec-cli.jar
#   - waifu2x-ncnn-vulkan 20220728 (agrandissement par IA, MIT) -> .tools/waifu2x/waifu2x-ncnn-vulkan.exe
#     (la version 2025 plante en mode processeur : garder celle-ci, voir PLAN.md)
#
# Attention : le zip ffdec_26.3.0.zip publié sur GitHub contient en fait la 26.2.1 (vérifié le 04/12/2026), alors que
# les exports de build/swf-export ont été faits avec une vraie 26.3.0. Les outils sont donc versionnés dans .tools/
# (voir .tools/README.md) ; ce script n'est qu'un recours si le dossier est abîmé. Il affiche la version réellement
# installée ; une autre version de FFDec peut exporter des images un peu différentes (git status après
# rebuild-exports.sh --pack pour le voir).
#
# Usage, dans Git Bash depuis la racine du projet :
#   ./install-tools.sh                           -> installe ce qui manque (outil déjà présent laissé tel quel)
#   ./install-tools.sh --force                   -> réinstalle les deux
#   FFDEC_VERSION=26.6.0 ./install-tools.sh --force   -> une autre version de FFDec
# Puis : ./rebuild-exports.sh
set -e
cd "$(dirname "$0")"
TOOLS=${TOOLS_DIR:-.tools}
FORCE=0
[ "$1" = --force ] && FORCE=1
FFDEC_VERSION=${FFDEC_VERSION:-26.3.0}
WAIFU2X_VERSION=20220728
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT

# install <dossier dans .tools> <fichier témoin> <url du zip>
install() {
  local name=$1 marker=$2 url=$3
  local dir="$TOOLS/$name"
  if [ -f "$dir/$marker" ] && [ $FORCE = 0 ]; then
    echo "$dir : déjà installé"
    return
  fi
  echo "=== $name : $url"
  curl -fL --retry 3 -o "$TMP/$name.zip" "$url"
  mkdir -p "$TMP/$name"
  unzip -q "$TMP/$name.zip" -d "$TMP/$name"
  # le zip de waifu2x contient un sous-dossier, celui de FFDec non : on prend le dossier du fichier témoin
  local found
  found=$(find "$TMP/$name" -name "$marker" -print -quit)
  if [ -z "$found" ]; then
    echo "$marker absent du zip $url" >&2
    exit 1
  fi
  rm -rf "$dir"
  mkdir -p "$TOOLS"
  mv "$(dirname "$found")" "$dir"
  echo "  -> $dir/$marker"
}

install ffdec ffdec-cli.jar \
  "https://github.com/jindrapetrik/jpexs-decompiler/releases/download/version$FFDEC_VERSION/ffdec_$FFDEC_VERSION.zip"
install waifu2x waifu2x-ncnn-vulkan.exe \
  "https://github.com/nihui/waifu2x-ncnn-vulkan/releases/download/$WAIFU2X_VERSION/waifu2x-ncnn-vulkan-$WAIFU2X_VERSION-windows.zip"

# version réelle de FFDec : première entrée « ## [x.y.z] » de son CHANGELOG
REAL=$(grep -m1 -o '^## \[[0-9.]*\]' "$TOOLS/ffdec/CHANGELOG.md" 2>/dev/null | tr -d '#[] ')
echo "FFDec installé : ${REAL:-inconnue} (exports d'origine faits avec la 26.3.0)"
[ "$REAL" = 26.3.0 ] || echo "  -> version différente : les images exportées peuvent légèrement changer" >&2
echo "Terminé : outils dans $TOOLS/ (ensuite ./rebuild-exports.sh pour recréer build/swf-export)"
