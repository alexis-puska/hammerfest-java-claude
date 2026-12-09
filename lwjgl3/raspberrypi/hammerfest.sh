#!/bin/sh
# Hammerfest pour Raspberry Pi 4 et 5 (RetroPie, Raspberry Pi OS) : lance le jeu avec le Java fourni dans jre/.
#   ./hammerfest.sh            plein écran
#   ./hammerfest.sh --fenetre  dans une fenêtre (depuis le bureau)
# Le jeu utilise OpenGL ES (option --gles) : textures ETC2 gardées compressées par la carte graphique.
# Depuis la console (RetroPie, sans bureau), un affichage X est démarré le temps de la partie (xinit).
# Sauvegarde (save.json) et journaux (hammerfest.log, hammerfest-erreur.log) dans ce dossier.

DIR=$(cd "$(dirname "$0")" && pwd)
cd "$DIR" || exit 1
JAVA="$DIR/jre/bin/java"
ARCH=$(cat "$DIR/ARCH" 2>/dev/null)

# Java fourni compatible avec le système ? (paquet arm64 sur un système 32 bits, ou l'inverse)
if ! "$JAVA" -version >/dev/null 2>&1; then
    bits=$(getconf LONG_BIT 2>/dev/null)
    echo "Le Java fourni ($ARCH) ne démarre pas sur ce système ($(uname -m), système ${bits:-?} bits)."
    if [ "$bits" = 64 ]; then
        echo "Télécharger le paquet Hammerfest-...-raspberrypi-arm64.tar.gz."
    elif [ "$bits" = 32 ]; then
        echo "Télécharger le paquet Hammerfest-...-raspberrypi-arm32.tar.gz."
    fi
    exit 1
fi

# Pas d'affichage graphique (console de RetroPie) : serveur X lancé pour la partie, qui relance ce script
if [ -z "$DISPLAY" ] && [ -z "$WAYLAND_DISPLAY" ]; then
    if [ -n "$HAMMERFEST_XINIT" ]; then
        echo "L'affichage X n'a pas démarré."
        exit 1
    fi
    if ! command -v xinit >/dev/null 2>&1; then
        echo "Pas d'affichage graphique, et xinit est absent pour en démarrer un. Installer une fois :"
        echo "  sudo apt install xserver-xorg xinit"
        exit 1
    fi
    export HAMMERFEST_XINIT=1
    VT=""
    v=$(fgconsole 2>/dev/null) && VT="vt$v"
    exec xinit "$DIR/hammerfest.sh" "$@" -- :0 $VT -nocursor -nolisten tcp
fi

FULLSCREEN=--fullscreen
for a in "$@"; do
    [ "$a" = "--fenetre" ] && FULLSCREEN=""
done

echo "Hammerfest $(cat "$DIR/VERSION" 2>/dev/null) ($ARCH), $(uname -m), $(date)" > "$DIR/hammerfest.log"
"$JAVA" -Dfile.encoding=UTF-8 -jar "$DIR/Hammerfest.jar" --gles $FULLSCREEN 2>&1 | tee -a "$DIR/hammerfest.log"
