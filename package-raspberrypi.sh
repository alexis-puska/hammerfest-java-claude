#!/usr/bin/env bash
# Paquets Raspberry Pi 4 / 5 : dist/Hammerfest-<version>-raspberrypi-<arm64|arm32>.tar.gz
#   ./gradlew lwjgl3:piJar               (jar avec les pages d'atlas en ETC2)
#   ./package-raspberrypi.sh [arm64] [arm32]   (les deux par défaut)
# Chaque paquet : Hammerfest/{hammerfest.sh, install-retropie.sh, hammerfest.png, hammerfest-logo.png,
# Hammerfest.jar, jre/ (Java 17 Temurin ARM), LISEZMOI.txt}.
# À lancer sous Linux (CI GitHub, ou WSL) : le tar doit garder les droits d'exécution (java, hammerfest.sh) et les
# liens symboliques du Java ARM, ce que le tar de Git Bash sous Windows ne garantit pas.
# Java ARM téléchargé depuis Adoptium (api.adoptium.net), gardé dans build/raspberrypi/ d'une fois sur l'autre.
set -euo pipefail
cd "$(dirname "$0")"

if [ "$(uname -s)" != Linux ]; then
    echo "À lancer sous Linux (CI GitHub ou WSL) : sous Windows, les droits d'exécution du Java ARM seraient perdus." >&2
    exit 1
fi

VERSION=$(grep '^projectVersion=' gradle.properties | cut -d= -f2 | tr -d '\r ')
JAR=lwjgl3/build/libs/hammerfest-pi.jar
[ -f "$JAR" ] || { echo "$JAR absent : lancer d'abord ./gradlew lwjgl3:piJar" >&2; exit 1; }
WORK=build/raspberrypi
mkdir -p "$WORK" dist
ARCHES=("$@")
[ ${#ARCHES[@]} -gt 0 ] || ARCHES=(arm64 arm32)

for arch in "${ARCHES[@]}"; do
    case "$arch" in
        arm64) adoptium=aarch64 ;;
        arm32) adoptium=arm ;;
        *) echo "architecture inconnue : $arch (arm64 ou arm32)" >&2; exit 1 ;;
    esac
    jre="$WORK/jre-$arch.tar.gz"
    if [ ! -s "$jre" ]; then
        echo "Java 17 ARM ($arch) : téléchargement"
        curl -fL --retry 3 -o "$jre.part" \
            "https://api.adoptium.net/v3/binary/latest/17/ga/linux/$adoptium/jre/hotspot/normal/eclipse?project=jdk"
        mv "$jre.part" "$jre"
    fi
    stage="$WORK/$arch"
    rm -rf "$stage"
    mkdir -p "$stage/Hammerfest/jre"
    tar -xzf "$jre" -C "$stage/Hammerfest/jre" --strip-components=1
    cp "$JAR" "$stage/Hammerfest/Hammerfest.jar"
    cp lwjgl3/raspberrypi/hammerfest.sh lwjgl3/raspberrypi/install-retropie.sh lwjgl3/raspberrypi/LISEZMOI.txt \
        "$stage/Hammerfest/"
    # images du menu Ports d'EmulationStation (install-retropie.sh) : capture du jeu, logo du titre agrandi ×2 (waifu2x)
    cp lwjgl3/raspberrypi/hammerfest-capture.png "$stage/Hammerfest/hammerfest.png"
    cp lwjgl3/raspberrypi/hammerfest-logo.png "$stage/Hammerfest/"
    # fins de ligne Unix quoi qu'il arrive (dépôt cloné sous Windows avec core.autocrlf)
    sed -i 's/\r$//' "$stage/Hammerfest/hammerfest.sh" "$stage/Hammerfest/install-retropie.sh" "$stage/Hammerfest/LISEZMOI.txt"
    chmod 755 "$stage/Hammerfest/hammerfest.sh" "$stage/Hammerfest/install-retropie.sh"
    chmod 644 "$stage/Hammerfest/LISEZMOI.txt" "$stage/Hammerfest/hammerfest.png" "$stage/Hammerfest/hammerfest-logo.png" \
        "$stage/Hammerfest/Hammerfest.jar"
    echo "$VERSION" > "$stage/Hammerfest/VERSION"
    echo "$arch" > "$stage/Hammerfest/ARCH"
    out="dist/Hammerfest-$VERSION-raspberrypi-$arch.tar.gz"
    rm -f dist/Hammerfest-*-raspberrypi-"$arch".tar.gz
    tar -czf "$out" -C "$stage" --owner=0 --group=0 Hammerfest
    echo "$out ($(du -h "$out" | cut -f1))"
done
