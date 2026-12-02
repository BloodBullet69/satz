# Release-Notizen

PR- und Issue-Nummern in den Notizen beziehen sich auf die nicht öffentliche Entwicklungshistorie.

Je Version eine Datei `<version>.md` (z. B. `0.6.4.md`), per PR auf `main`, bevor der Workflow **Release** mit *publish* läuft. Der Workflow übernimmt den Text als Release-Beschreibung und hängt Download-Name, Größe, SHA-256, Commit, versionCode und Zertifikat selbst an. Die Datei nennt deshalb keine SHA-256.

Aufbau:

~~~markdown
## Neu
- … (je Punkt die Nachweisstufe: G Telefon · E Emulator · R Replay · K kompiliert · T theoretisch · U ungeprüft)

## Ungeprüft
- …

## Bekannte Einschränkungen
- …

Installation über die bestehende Satz-Installation behält die verschlüsselten persönlichen Daten.
~~~
