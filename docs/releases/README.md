# Release-Notizen

Notes for each version, in German. A short English summary of every version is in the [changelog](../../CHANGELOG.md). Numbers like PR #63 refer to the earlier development history.

Je Version eine Datei `<version>.md` (z. B. `0.6.4.md`). Die Release-Seite übernimmt den Text und nennt dazu Download-Name, Größe, SHA-256, Commit, versionCode und Zertifikat.

Der Text ist öffentlich, schlicht und ehrlich: was neu ist, was behoben wurde und echte bekannte Einschränkungen. Er nennt keine Prüfkürzel, keine Messprotokolle und keine Testanleitung. Stehen Gerätetests noch aus, heißt es höchstens neutral „wird noch auf weiteren Geräten getestet“. Dasselbe gilt für den Abschnitt der Version im Changelog, aus dem der englische Release-Text entsteht. `scripts/release/check_notes.py` bricht die Veröffentlichung sonst ab.

Aufbau:

~~~markdown
# Satz <version>

Ein bis drei Sätze, worum es geht.

## Neu
- …

## Behoben
- …

## Bekannte Einschränkungen
- …

Installation über die bestehende Satz-Installation behält die verschlüsselten persönlichen Daten.
~~~

Lesbarkeit (GitHub-Release-Seite): Je Punkt eine Zeile als Listenpunkt, keine Textwand. Hauptneuerungen beginnen mit „**Neu:**“ (englisch „**New:**“), nie mit „Highlight“. Der englische Abschnitt in `CHANGELOG.md` gliedert sich ab 0.10.3 mit `### New`, `### Better`, `### Fixed`, `### Privacy` und `### Known limitations` (nur die nötigen) und Listenpunkten; `publish-public.yml` behält dafür Leerzeilen (ältere Abschnitte bleiben Fließtext). Defekte Funktionen werden nicht als Funktion versprochen.

## Neu in Satz (Fenster in der App)

Nach einem Update zeigt die App beim ersten Öffnen einmal, was neu ist; unter Über › Neu in Satz steht die ganze Liste. Die Texte stehen in [`app/assets/whatsnew.txt`](../../app/assets/whatsnew.txt), Deutsch und Englisch in derselben Zeile. Jedes Release trägt dort im Versions-PR seinen Block ein; der Workflow **Release** veröffentlicht sonst nicht (`scripts/release/check_whatsnew.py --release`).

~~~text
== 0.9.0 63
neu | Wischtippen: Halte den Finger auf dem ersten Buchstaben und fahre über die Tastatur. | Swipe typing: Hold your finger on the first letter and slide across the keyboard.
besser | Korrektur: Repariert mehr starke Vertipper. | Correction: Fixes more badly mistyped words.
behoben | Tastenvorschau: Erscheint wieder zuverlässig. | Key preview: Shows up reliably again.
~~~

Regeln, bei jeder Version gleich:

- **Kopf:** `== <versionName> <versionCode>`, neueste Version oben. Mit `leise` am Ende (`== 0.9.1 64 leise`) steht die Version nur in der Liste, ohne Fenster; für Releases ohne etwas, das man im Alltag bemerkt.
- **Hauptneuerung:** Eine Zeile mit `neu!` statt `neu` hebt sich in der App ab (eigener getönter Block mit Namen in Akzentfarbe und der gewohnten Beschriftung „Neu“, oberhalb der übrigen Zeilen). Nur für etwas, das man im Alltag als große Neuerung bemerkt (zum Beispiel Wischtippen, geteilte Tastatur, neue Designs), höchstens 2 je Version; Kleinigkeiten und Fehlerkorrekturen bleiben `besser` oder `behoben`.
- **Zeilen:** 1 bis 4, in der Reihenfolge `neu`, `besser`, `behoben` (in der App: Neu, Verbessert, Behoben). Gibt es mehr, nur das Wichtigste; der Rest steht in der Release-Notiz.
- **Form:** `<Name der Sache>: <ein Satz>.` Höchstens 100 Zeichen je Sprache. Der Name ist das Wort, das die App für die Sache benutzt („Tastenvorschau“, „Nur Englisch“).
- **Ton:** Du-Form, Präsens, Alltagssprache. Neues sagt, wie man es benutzt oder wo man es findet („Halte …“, „Unter Design › Charakter.“). Behobenes sagt, was jetzt nicht mehr passiert. Menüwege exakt wie in der App (`values-de`, `values`).
- **Nicht hinein:** Prüfkürzel, Testhinweise, PR- oder Issue-Nummern, Messzahlen, Gerätenamen, Fachbegriffe (Lexikon, Decoder, Schwelle), bekannte Einschränkungen (die stehen in der Release-Notiz) und Funktionen der privaten Bauvariante.
- **Ehrlich:** Nur, was in dieser Version wirklich drin ist. Die Zeilen entstehen mit der Release-Notiz und sagen nichts, was die Notiz nicht auch sagt.
