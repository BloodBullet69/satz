#!/bin/bash
# Einmalig: lädt die Abhängigkeiten des Render-Werkzeugs in einen Cache außerhalb des Repos und übersetzt die Ersatzklassen.
# Braucht JDK 17+, Maven und Zugriff auf Maven Central. Cache: $SATZ_RENDER_CACHE (Standard ~/.cache/satz-render), ca. 1 GB.
set -e
HERE=$(cd "$(dirname "$0")" && pwd); CACHE=${SATZ_RENDER_CACHE:-$HOME/.cache/satz-render}
mkdir -p "$CACHE/lib" "$CACHE/aapt" "$CACHE/stubs"
mvn -q -f "$HERE/pom.xml" dependency:copy-dependencies -DoutputDirectory="$CACHE/lib"
# Das aapt aus den Paketquellen liest die Ressourcentabelle von API 35 nicht; für -I genügt die 14er android-all.
mvn -q dependency:copy -Dartifact=org.robolectric:android-all:14-robolectric-10818077 -DoutputDirectory="$CACHE/aapt"
CP=$(ls "$CACHE"/lib/*.jar | grep -v "android-all" | tr '\n' ':')
javac -nowarn -proc:none -cp "$CACHE/lib/android-all-15-robolectric-13954326.jar:$CP" -d "$CACHE/stubs" $(find "$HERE/stubs" -name '*.java')
echo "Render-Cache bereit: $CACHE"
