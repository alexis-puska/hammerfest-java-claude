#!/bin/sh
# Ajoute Hammerfest au système Ports d'EmulationStation (RetroPie), lancé à la manette comme les autres jeux.
#   ./install-retropie.sh                 installe l'entrée (et propose d'installer X s'il manque)
#   ./install-retropie.sh --oui           sans question : installe X s'il manque (sudo apt)
#   ./install-retropie.sh --desinstaller  retire l'entrée (le dossier Hammerfest et la sauvegarde restent)
# À lancer avec l'utilisateur de RetroPie (pi), sans sudo : sudo n'est demandé que pour installer X.
# Ensuite : redémarrer EmulationStation (Start > Quit > Restart EmulationStation).
# Le jeu reste dans ce dossier : le déplacer ensuite demande de relancer ce script.

DIR=$(cd "$(dirname "$0")" && pwd)
PORTS="$HOME/RetroPie/roms/ports"
PORT_SCRIPT="$PORTS/Hammerfest.sh"
RUNCOMMAND=/opt/retropie/supplementary/runcommand/runcommand.sh
CONFIG_DIR=/opt/retropie/configs/ports/hammerfest
MEDIA="$HOME/.emulationstation/downloaded_images/ports"
IMAGE="$MEDIA/hammerfest.png"            # capture du jeu (logo si absente)
MARQUEE="$MEDIA/hammerfest-marquee.png"  # logo du titre, bandeau des thèmes qui l'affichent
# Liste de jeux lue par EmulationStation : celle du dossier des jeux si elle existe, sinon celle de ~/.emulationstation
if [ -f "$PORTS/gamelist.xml" ]; then
    GAMELIST="$PORTS/gamelist.xml"
else
    GAMELIST="$HOME/.emulationstation/gamelists/ports/gamelist.xml"
fi

OUI=""
DESINSTALLER=""
for a in "$@"; do
    case "$a" in
        --oui) OUI=1 ;;
        --desinstaller) DESINSTALLER=1 ;;
        *) echo "Option inconnue : $a (--oui, --desinstaller)"; exit 1 ;;
    esac
done

if [ "$(id -u)" = 0 ]; then
    echo "Lancer sans sudo, avec l'utilisateur de RetroPie (pi) : ./install-retropie.sh"
    exit 1
fi
if [ ! -d "$HOME/RetroPie/roms" ]; then
    echo "RetroPie introuvable ($HOME/RetroPie/roms absent) : lancer avec l'utilisateur de RetroPie."
    exit 1
fi

# Retire l'entrée Hammerfest de la liste de jeux (bloc <game> dont le chemin est ./Hammerfest.sh), puis
# avec $1 = ajouter, l'ajoute à la fin. Les autres jeux de la liste sont gardés tels quels.
gamelist_maj() {
    mkdir -p "$(dirname "$GAMELIST")"
    [ -f "$GAMELIST" ] || [ "$1" != ajouter ] || printf '<?xml version="1.0"?>\n<gameList>\n</gameList>\n' > "$GAMELIST"
    [ -f "$GAMELIST" ] || return 0
    tmp="$GAMELIST.tmp"
    awk -v ajouter="$1" -v image="$IMAGE" -v marquee="$MARQUEE" '
        function entree() {
            print "\t<game>"
            print "\t\t<path>./Hammerfest.sh</path>"
            print "\t\t<name>Hammerfest</name>"
            print "\t\t<desc>Portage des Cavernes de Hammerfest (Motion Twin, 2006) : Igor le bonhomme de neige descend les 100 niveaux du puits de Hammerfest. Licence CC BY-NC-SA 4.0.</desc>"
            print "\t\t<image>" image "</image>"
            print "\t\t<marquee>" marquee "</marquee>"
            print "\t\t<developer>Motion Twin</developer>"
            print "\t\t<publisher>Motion Twin</publisher>"
            print "\t\t<releasedate>20060227T000000</releasedate>"
            print "\t\t<genre>Plates-formes</genre>"
            print "\t\t<players>1-2</players>"
            print "\t</game>"
        }
        bloc != "" || /<game[ >]/ {
            bloc = bloc $0 "\n"
            if ($0 ~ /<\/game>/) {
                if (bloc !~ /<path>\.\/Hammerfest\.sh<\/path>/) printf "%s", bloc
                bloc = ""
            }
            next
        }
        /<gameList[ ]*\/>/ {
            print "<gameList>"
            if (ajouter == "ajouter") entree()
            print "</gameList>"
            next
        }
        /<\/gameList>/ { if (ajouter == "ajouter") entree() }
        { print }
    ' "$GAMELIST" > "$tmp" && mv "$tmp" "$GAMELIST"
}

if [ -n "$DESINSTALLER" ]; then
    rm -f "$PORT_SCRIPT" "$IMAGE" "$MARQUEE"
    rm -rf "$CONFIG_DIR"
    gamelist_maj retirer
    echo "Hammerfest retiré du menu Ports. Redémarrer EmulationStation (Start > Quit > Restart EmulationStation)."
    echo "Le dossier $DIR (jeu, sauvegarde) n'est pas supprimé."
    exit 0
fi

if [ ! -x "$DIR/hammerfest.sh" ]; then
    echo "hammerfest.sh introuvable dans $DIR : lancer ce script depuis le dossier Hammerfest décompressé."
    exit 1
fi
if ! "$DIR/jre/bin/java" -version >/dev/null 2>&1; then
    echo "Le Java fourni ($(cat "$DIR/ARCH" 2>/dev/null)) ne démarre pas sur ce système ($(uname -m)) :"
    echo "prendre le paquet $( [ "$(getconf LONG_BIT 2>/dev/null)" = 64 ] && echo arm64 || echo arm32 ) (getconf LONG_BIT donne 64 ou 32)."
    exit 1
fi

# Serveur X : RetroPie n'en a pas, le jeu en démarre un le temps de la partie (xinit)
if ! command -v xinit >/dev/null 2>&1 || ! { command -v Xorg >/dev/null 2>&1 || [ -x /usr/lib/xorg/Xorg ]; }; then
    echo "Le jeu a besoin d'un serveur X (xserver-xorg, xinit), absent de ce système."
    rep=""
    if [ -n "$OUI" ]; then
        rep=o
    elif [ -t 0 ]; then
        printf "L'installer maintenant (sudo apt install xserver-xorg xinit) ? [O/n] "
        read -r rep
        [ -z "$rep" ] && rep=o
    fi
    case "$rep" in
        o|O|oui|y|Y|yes)
            sudo apt-get update && sudo apt-get install -y xserver-xorg xinit || {
                echo "Installation de X échouée : l'entrée Ports est quand même ajoutée, à relancer plus tard."
            } ;;
        *)
            echo "Non installé : le faire avant de jouer : sudo apt install xserver-xorg xinit" ;;
    esac
fi

# Script du menu Ports : par runcommand comme les ports de RetroPie (journal /dev/shm/runcommand.log),
# sinon lancement direct
mkdir -p "$PORTS" "$MEDIA"
if [ -x "$RUNCOMMAND" ] && mkdir -p "$CONFIG_DIR" 2>/dev/null && [ -w "$CONFIG_DIR" ]; then
    {
        echo "hammerfest = \"'$DIR/hammerfest.sh'\""
        echo "default = \"hammerfest\""
    } > "$CONFIG_DIR/emulators.cfg"
    {
        echo "#!/bin/bash"
        echo "# Hammerfest (installé par $DIR/install-retropie.sh)"
        echo "\"$RUNCOMMAND\" 0 _PORT_ \"hammerfest\" \"\""
    } > "$PORT_SCRIPT"
    LANCEMENT="runcommand ($CONFIG_DIR/emulators.cfg)"
else
    {
        echo "#!/bin/bash"
        echo "# Hammerfest (installé par $DIR/install-retropie.sh)"
        echo "\"$DIR/hammerfest.sh\""
    } > "$PORT_SCRIPT"
    LANCEMENT="direct"
fi
chmod 755 "$PORT_SCRIPT"
if [ -f "$DIR/hammerfest.png" ]; then cp "$DIR/hammerfest.png" "$IMAGE"; else cp "$DIR/hammerfest-logo.png" "$IMAGE"; fi
cp "$DIR/hammerfest-logo.png" "$MARQUEE"
gamelist_maj ajouter

echo "Hammerfest ajouté au menu Ports d'EmulationStation :"
echo "  $PORT_SCRIPT (lancement $LANCEMENT)"
echo "  $GAMELIST (nom, description, capture, logo)"
echo "Redémarrer EmulationStation (Start > Quit > Restart EmulationStation) pour le voir."
echo "Dans le jeu : « Quitter » du menu principal revient à EmulationStation."
