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
