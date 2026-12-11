#!/bin/bash
# Rendert die echten Settings-Screens als PNG (Nachweisstufe R, kein Emulator). Siehe README.md.
# Aufruf: render.sh <empty|few|filled> <Seiten mit Komma|all> <Ausgabeordner> [-Drender.locale=en] [-Drender.font=1.3] [-Drender.height=2400] [-Drender.off=learn] [-Drender.type=ei] [-Drender.many=120]
set -e
HERE=$(cd "$(dirname "$0")" && pwd); APP=$(cd "$HERE/../.." && pwd); CACHE=${SATZ_RENDER_CACHE:-$HOME/.cache/satz-render}
STATE=${1:-filled}; PAGES=${2:-all}; OUT=${3:-$CACHE/out}; shift $(( $# < 3 ? $# : 3 ))
export JAVA_TOOL_OPTIONS= _JAVA_OPTIONS=
[ -d "$CACHE/lib" ] || { echo "Cache fehlt: zuerst $HERE/setup.sh ausführen" >&2; exit 2; }
AALL="$CACHE/lib/android-all-15-robolectric-13954326.jar"
B="$CACHE/build"; rm -rf "$B"; mkdir -p "$B/gen" "$B/classes" "$B/cfg/com/android/tools" "$B/assets"
# Schriften und kleine Texte mitpacken, sonst rendert Roboto statt Inter und JetBrains Mono. Modelle bleiben draußen.
cp -r "$APP/assets/fonts" "$B/assets/"; [ -d "$APP/assets/themes" ] && cp -r "$APP/assets/themes" "$B/assets/"; find "$APP/assets" -maxdepth 1 \( -name "*.txt" -o -name "*.tsv" \) -size -5000k -exec cp {} "$B/assets/" \;
# Eingabe-Prüfungen mit Autokorrektur brauchen das Lexikon (SATZ_RENDER_LEX=1, 55 MB, nur dann).
[ -n "${SATZ_RENDER_LEX:-}" ] && cp "$APP/assets/lex.pack" "$APP/assets/lang.share" "$B/assets/"
# Wisch-Prüfungen brauchen das Wischmodell (SATZ_RENDER_SWIPE=<Pfad zu swipe.onnx>, oder 1 für das der App).
[ -n "${SATZ_RENDER_CONTEXT:-}" ] && cp "$APP/assets/context.onnx" "$B/assets/"
[ -n "${SATZ_RENDER_SWIPE:-}" ] && { if [ -f "$SATZ_RENDER_SWIPE" ]; then cp "$SATZ_RENDER_SWIPE" "$B/assets/swipe.onnx"; else cp "$APP/assets/swipe.onnx" "$B/assets/"; fi; }
# Bauvariante (SATZ_VARIANT=<name>, Ordner app/<name>/): ihre Ressourcen als Overlay und ihre Quellen dazu, wie scripts/release/build.sh.
RES=(-S "$APP/res"); SRC=("$APP/src")
if [ -n "${SATZ_VARIANT:-}" ]; then RES+=(-S "$APP/$SATZ_VARIANT/res" --auto-add-overlay); SRC+=("$APP/$SATZ_VARIANT/src"); fi
aapt package -f -m -J "$B/gen" -M "$APP/AndroidManifest.xml" "${RES[@]}" -A "$B/assets" -I "$CACHE/aapt/android-all-14-robolectric-10818077.jar" -F "$B/res.apk"
printf 'android_merged_manifest=%s\nandroid_merged_resources=%s\nandroid_resource_apk=%s\nandroid_merged_assets=%s\nandroid_custom_package=ink.satz.keyboard\n' \
  "$APP/AndroidManifest.xml" "$APP/res" "$B/res.apk" "$APP/assets" > "$B/cfg/com/android/tools/test_config.properties"
CP=$(ls "$CACHE"/lib/*.jar | grep -v "android-all" | tr '\n' ':')
# Die ganze App wird übersetzt (zugleich Compile-Check, Stufe K); nur der Sprachdienst ist durch einen leeren Dienst ersetzt.
find "${SRC[@]}" -name "*.java" ! -name "SpeechService.java" > "$B/files.txt"
# The stand-in is written here, not kept as a second ink.satz.SpeechService in the repository (CodeQL would see two classes).
mkdir -p "$B/gen/ink/satz"; cat > "$B/gen/ink/satz/SpeechService.java" <<'JAVA'
package ink.satz;
/** Render-only stand-in: the real service needs the sherpa-onnx classes, which the desktop render does not load. */
public final class SpeechService extends android.app.Service {
    @Override public android.os.IBinder onBind(android.content.Intent intent){return null;}
}
JAVA
find "$B/gen" "$HERE/src" -name "*.java" >> "$B/files.txt"; echo "$APP/qa/DesignFixtures.java" >> "$B/files.txt"
javac -nowarn -encoding UTF-8 -proc:none -cp "$AALL:$CP$CACHE/stubs" -d "$B/classes" @"$B/files.txt" 2>&1 | grep -v "^Note:" || true
[ -f "$B/classes/ink/satz/RenderScreens.class" ] || { echo "Compile fehlgeschlagen" >&2; exit 1; }
# android-all steht am Ende des Classpath, sonst fehlen Robolectric die instrumentierten Klassen.
java -cp "$B/classes:$B/cfg:$CACHE/stubs:$CP$AALL" -Drobolectric.offline=true -Drobolectric.dependency.dir="$CACHE/lib" \
  -Drobolectric.logging=stderr -Drobolectric.pixelCopyRenderMode=hardware -Drender.state="$STATE" -Drender.pages="$PAGES" -Drender.out="$OUT" "$@" \
  org.junit.runner.JUnitCore "${SATZ_RENDER_CLASS:-ink.satz.RenderScreens}" 2>&1 | grep -v "^WARNING\|^Picked" | tail -40
