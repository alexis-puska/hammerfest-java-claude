#!/bin/sh
# Hammerfest pour Raspberry Pi 4 et 5 (RetroPie, Raspberry Pi OS) : lance le jeu avec le Java fourni dans jre/.
#   ./hammerfest.sh            plein écran (fenêtre sans bords de la taille de l'écran : le plein écran
#                              exclusif reste noir sur Raspberry Pi 4)
#   ./hammerfest.sh --fenetre  dans une fenêtre (depuis le bureau)
# Le jeu utilise OpenGL ES (option --gles) : textures ETC2 gardées compressées par la carte graphique.
# Depuis la console (RetroPie, Recalbox, SSH...) : rejoint le bureau déjà lancé, sinon démarre un affichage X
# le temps de la partie (xinit).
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

# Affichage X déjà en marche (bureau de Raspberry Pi OS, X11 ou Xwayland) : son numéro (:0...), sinon rien.
# Signe : verrou /tmp/.X<n>-lock d'un processus vivant et prise /tmp/.X11-unix/X<n>.
running_x() {
    for lock in /tmp/.X[0-9]-lock /tmp/.X[0-9][0-9]-lock; do
        [ -f "$lock" ] || continue
        n=${lock#/tmp/.X}
        n=${n%-lock}
        pid=$(tr -d ' \n' < "$lock" 2>/dev/null)
        if [ -n "$pid" ] && [ -d "/proc/$pid" ] && [ -S "/tmp/.X11-unix/X$n" ]; then
            echo ":$n"
            return 0
        fi
    done
    return 1
}

# Terminal sans DISPLAY (console, SSH, sudo) : on rejoint l'affichage X en marche, sinon (console de RetroPie,
# Recalbox) un serveur X est lancé pour la partie et relance ce script.
if [ -z "$DISPLAY" ]; then
    X_EN_MARCHE=$(running_x)
    if [ -n "$X_EN_MARCHE" ]; then
        export DISPLAY="$X_EN_MARCHE"
        # Lancé par sudo : droit d'accès à l'affichage de l'utilisateur qui a lancé sudo
        if [ -z "$XAUTHORITY" ] && [ -n "$SUDO_USER" ]; then
            home=$(getent passwd "$SUDO_USER" | cut -d: -f6)
            [ -f "$home/.Xauthority" ] && export XAUTHORITY="$home/.Xauthority"
        fi
        echo "Affichage graphique déjà lancé ($DISPLAY) : le jeu s'ouvre dessus."
        if command -v xset >/dev/null 2>&1 && ! xset q >/dev/null 2>&1; then
            echo "Accès refusé à l'affichage $DISPLAY : lancer le jeu depuis un terminal du bureau,"
            echo "avec l'utilisateur de la session graphique."
            exit 1
        fi
    elif [ -n "$WAYLAND_DISPLAY" ]; then
        echo "Session Wayland sans affichage X (Xwayland) : le jeu a besoin de X11 ou de Xwayland."
        exit 1
    else
        if [ -n "$HAMMERFEST_XINIT" ]; then
            echo "L'affichage X n'a pas démarré."
            exit 1
        fi
        if ! command -v xinit >/dev/null 2>&1; then
            echo "Pas d'affichage graphique, et xinit est absent pour en démarrer un. Installer une fois :"
            echo "  sudo apt install xserver-xorg xinit"
            exit 1
        fi
        # Premier numéro d'affichage libre (un verrou laissé par un X arrêté brutalement est sauté)
        n=0
        while [ -e "/tmp/.X$n-lock" ] || [ -e "/tmp/.X11-unix/X$n" ]; do
            n=$((n + 1))
        done
        export HAMMERFEST_XINIT=1
        VT=""
        v=$(fgconsole 2>/dev/null) && VT="vt$v"
        exec xinit "$DIR/hammerfest.sh" "$@" -- ":$n" $VT -nocursor -nolisten tcp
    fi
fi

FULLSCREEN=--fullscreen
for a in "$@"; do
    [ "$a" = "--fenetre" ] && FULLSCREEN=""
done

echo "Hammerfest $(cat "$DIR/VERSION" 2>/dev/null) ($ARCH), $(uname -m), $(date)" > "$DIR/hammerfest.log"
"$JAVA" -Dfile.encoding=UTF-8 -jar "$DIR/Hammerfest.jar" --gles --borderless $FULLSCREEN 2>&1 | tee -a "$DIR/hammerfest.log"
