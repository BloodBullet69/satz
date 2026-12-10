# Entscheidungsvorlage: Adresse und E-Mail auf einmal in alle Formularfelder

Stand 01.12.2026. Vergleich, Entscheidung und Datenmodell; A umgesetzt in PR #70, B offen.

**Entscheidung (Maintainer, 30.11.2026):** A und B, beides wählbar. Zuerst A (Autofill in der Leiste, mit Schalter in der App), danach B als optionaler eigener Satz-Autofill-Dienst. Der Wunsch des Maintainers gilt als Grundsatzfreigabe für B; das Datenmodell unten ist vor der Umsetzung festgehalten (freigabepflichtig: neue Datenart, neuer Systemdienst). C ist verworfen.

## Wunsch

Wunsch (30.11.): In einem Formular mit einem Tipp „meine Adresse eintragen“, und Straße, Hausnummer, PLZ, Ort usw. landen in den richtigen Feldern, wie bei Google. Genauso mit der E-Mail-Adresse. In Passwortfeldern weder lernen noch vorschlagen. Persönliche Angaben in der App abschaltbar, standardmäßig an (Schalter `learnEntries` aus PR #69).

Was schon da ist (PR #64, #69): E-Mail-Adressen, Namen und Adresszeilen werden je Feld gelernt und im Feld ihrer Art vorn in der Leiste angeboten. In Adressfeldern zeigt die Leiste auf Wunsch des Maintainers normale Wortvorschläge. Das füllt immer nur das Feld, in dem der Cursor steht.

## Die technische Grenze

Eine Tastatur schreibt nur in das Feld, das gerade den Fokus hat (`InputConnection`). Sie sieht weder die anderen Felder des Formulars noch deren Beschriftung. Mehrere Felder auf einmal füllt unter Android nur das **Autofill-Framework** (seit Android 8, API 26): Ein Autofill-Dienst bekommt die Struktur des ganzen Bildschirms, erkennt die Felder (Autofill-Hinweise wie `postalCode`, HTML-`autocomplete`, Feldart) und liefert einen Datensatz, den das System mit einem Tipp in alle Felder schreibt.

Seit Android 11 (API 30) kann die Tastatur diese Autofill-Vorschläge in ihrer eigenen Leiste zeigen statt in einem Aufklappmenü am Feld (*Inline-Vorschläge*). Die Tastatur bekommt dabei fertig gezeichnete Ansichten des Dienstes (`InlineContentView`) und sieht deren Inhalt nicht. Unterstützt die Tastatur das nicht, zeigt Android die Vorschläge wie vor Android 11 als Menü am Feld ([Android-Doku](https://developer.android.com/identity/autofill/ime-autofill)).

Satz unterstützt heute keine Inline-Vorschläge (`app/res/xml/method.xml` ohne `supportsInlineSuggestions`). **Folgerung (T):** Ist auf dem Telefon ein Autofill-Dienst mit gespeicherter Adresse aktiv (Google oder Samsung Pass), sollte schon heute beim Antippen eines Adressfelds ein Menü am Feld erscheinen, das alle Felder füllt. Das ist vor jeder Entscheidung auf dem Telefon zu prüfen (G).

Nur **ein** Autofill-Dienst ist unter Android gleichzeitig der bevorzugte (Systemeinstellung „Passwörter, Passkeys und Autofill“). Passkey- und Passwort-Anbieter über Credential Manager können seit Android 14 zusätzlich aktiv sein, das klassische Autofill in Formularen kommt aber vom einen bevorzugten Dienst (T, nach Android-Einstellungen; auf dem Referenztelefon zu prüfen). Chrome nutzt fremde Autofill-Dienste erst, wenn in Chrome „Autofill-Dienste › Autofill mit einem anderen Dienst“ gewählt ist (ab Chrome 131/135, [Android Developers Blog](https://android-developers.googleblog.com/2024/10/chrome-3p-autofill-services.html)); sonst füllt Chrome mit seinem eigenen Google-Autofill und zeigt gespeicherte Adressen in einer eigenen Zeile über der Tastatur, unabhängig von Satz (T).

## Ansätze

### A · Leiste zeigt die Autofill-Vorschläge des vorhandenen Dienstes (Inline, API 30+)

Satz meldet `supportsInlineSuggestions` und implementiert `onCreateInlineSuggestionsRequest` und `onInlineSuggestionsResponse`. Die Vorschläge des Dienstes, den der Nutzer ohnehin nutzt (Google, Samsung Pass, Bitwarden …), erscheinen als Chips in der Satz-Leiste. Ein Tipp füllt alle Felder; das erledigt der Dienst, nicht Satz.

- **Daten:** Satz speichert nichts Neues und sieht die Inhalte der Chips nicht. Keine neue Datenart, keine neue Berechtigung. Woher die Adresse kommt, entscheidet der gewählte Dienst (bei Google im Konto, also nicht offline; das liegt außerhalb von Satz).
- **Passwortfelder:** Satz fordert in Passwortfeldern keine Inline-Vorschläge an. Dann zeigt Android das Menü des Passwortdiensts wie heute am Feld; Satz zeigt dort nichts.
- **Android:** ab 11 (das Referenztelefon hat 14 bis 16). Unter 11 bleibt das Menü am Feld wie heute.
- **Aufwand:** klein bis mittel, etwa 1–2 Tage. `SatzIME` (Anfrage, Antwort, Chips in die Leiste), `method.xml`. Das Aussehen der Chips gibt Satz als Stil-Bundle vor; die Hilfsklassen dafür liegen in AndroidX (`androidx.autofill.inline`). Ohne AndroidX entweder leeres Bundle (Standardaussehen des Dienstes) oder die wenigen Klassen (Apache-2.0) als Quelltext übernehmen. Emulatorprüfung braucht einen Autofill-Dienst im Emulator (Google-Konto oder ein kleiner Testdienst in `app/qa/`).
- **Freigabe:** Änderung an der Vorschlagsleiste (Tastatur-UI) braucht die Freigabe des Maintainers. Board und Tasten bleiben gleich.
- **Grenze:** Füllt nur, was der vorhandene Dienst kennt. Hat der Nutzer dort keine Adresse, passiert nichts.

### B · Satz wird selbst Autofill-Dienst mit lokal gespeicherter Adresse

Neue Komponente `SatzAutofill extends AutofillService` mit `android:permission="android.permission.BIND_AUTOFILL_SERVICE"` (das ist eine Bindungsrechte-Angabe, keine `uses-permission`; im Berechtigungsdialog erscheint nichts) und `meta-data android.autofill`. Der Nutzer wählt Satz in den Android-Einstellungen als Autofill-Dienst und in Chrome „Autofill mit einem anderen Dienst“.

- **Daten:** Neue Datenart „Profil“: Vorname, Nachname, Straße, Hausnummer, Adresszusatz, PLZ, Ort, Land, E-Mail, Telefon, eingegeben in den Einstellungen (nicht aus dem Tippen erraten, das wäre bei zerlegten Adressen zu fehleranfällig). Im Vault verschlüsselt (`profile.v1`), unter „Persönliche Angaben lernen“ abschaltbar, löschbar. Optional später: nach dem Absenden eines Formulars fragt Android „In Satz speichern?“ (`SaveInfo`), nur mit ausdrücklicher Bestätigung, nie für Passwörter.
- **Datenschutz:** Ein Autofill-Dienst bekommt bei jedem Formular die Bildschirmstruktur fremder Apps. Satz dürfte daraus nur Feldarten lesen, nie Inhalte speichern oder loggen. Passwortfelder (Feldart oder Hinweis `password`) werden übersprungen, nie gefüllt, nie gespeichert. Offline bleibt gewahrt (keine Netzwerkberechtigung).
- **Hauptnachteil:** Satz **ersetzt** den bisherigen Autofill-Dienst. Wer Google oder Samsung Pass für Passwörter in Apps nutzt, verliert dort das Ausfüllen (Passkeys über Credential Manager bleiben, T). Satz müsste dann selbst Passwörter verwalten, was ausdrücklich nicht gewollt ist.
- **Android:** ab 8 (alle Satz-Geräte), Inline-Chips in der Leiste zusätzlich ab 11, wenn A ebenfalls gebaut ist.
- **Aufwand:** groß, etwa 1–2 Wochen. Feld-Erkennung über Autofill-Hinweise, HTML-`autocomplete` und deutsche/englische Beschriftungen („Straße“, „PLZ“, „Hausnr.“), Aufteilung von Straße und Hausnummer, wenn ein Formular nur ein Feld hat, Datensatz mit Darstellung fürs Menü und für die Leiste, Einstellungsseite fürs Profil, Prüfung in Chrome, Samsung Internet und typischen Apps.
- **Freigabe:** neue Datenart, neuer Systemdienst, Einstellungen-Screen; braucht die Freigabe des Maintainers.

### C · Nur die Tastatur füllt der Reihe nach

Satz zeigt in einem erkannten Adressfeld einen Chip „Adresse eintragen“, schreibt den passenden Teil, springt mit `IME_ACTION_NEXT` ins nächste Feld und füllt dort weiter, bis ein unbekanntes Feld kommt.

- **Ohne** neuen Dienst und ohne Konflikt mit dem Passwortdienst, aber: Die Tastatur kennt nur die Feldart aus `EditorInfo`. Chrome kennzeichnet Namens- und Adressfelder nicht (Emulator, PR #64), Straße und Ort haben meist dieselbe Feldart, die Reihenfolge der Felder ist unbekannt. Hohe Gefahr, den Ort in das Straßenfeld zu schreiben oder in ein fremdes Feld zu springen. Verstößt gegen Priorität 1 (keine unerwünschte Einfügung). **Nicht empfohlen.**

### D · Bei Einzelfeldern bleiben

Stand nach #64/#69. Kein weiterer Aufwand, kein „alle Felder“. Das Menü des vorhandenen Autofill-Dienstes am Feld (siehe oben) deckt den Wunsch dann eventuell schon ab.

## Vergleich

| | A Inline-Leiste | B Satz-Autofill | C Tastatur-Kette | D Einzelfeld |
|---|---|---|---|---|
| Alle Felder mit einem Tipp | ja, über den vorhandenen Dienst | ja, aus Satz | unzuverlässig | nein |
| Neue Datenart in Satz | nein | ja (Profil) | ja (Profil) | nein |
| Neuer Systemdienst / Manifest | nur `supportsInlineSuggestions` | `AutofillService` + `BIND_AUTOFILL_SERVICE` | nein | nein |
| Passwortdienst bleibt nutzbar | ja | nein, wird ersetzt | ja | ja |
| Passwortfelder | Satz zeigt nichts, Menü wie heute | übersprungen | übersprungen | nichts |
| Android | ab 11, darunter Menü | ab 8 | ab 9 (minSdk) | alle |
| Aufwand | 1–2 Tage | 1–2 Wochen | 3–5 Tage | 0 |
| Risiko falsche Einfügung | gering (Dienst füllt) | mittel (eigene Feld-Erkennung) | hoch | keins |
| Offline | Satz ja; Daten beim gewählten Dienst | ja | ja | ja |

## Empfehlung

**A umsetzen**, B als spätere Option offen halten, C verwerfen.

Gründe: A liefert das Google-Erlebnis (Adresse und E-Mail mit einem Tipp in alle Felder, direkt in der Leiste) mit dem kleinsten Eingriff. Satz bekommt keine neue Datenart und sieht die Inhalte nicht. Der Passwortdienst des Nutzers bleibt unberührt, und Satz zeigt in Passwortfeldern nichts. B hält die Adresse zwar ganz in Satz, verdrängt aber den Passwortdienst und kostet ein Vielfaches; das lohnt sich erst, wenn der Nutzer seine Adresse ausdrücklich nicht bei Google oder Samsung haben will.

Vor dem Bau eine Telefonprüfung (G, zwei Minuten): In Chrome ein Adressformular öffnen und ins Straßenfeld tippen. Erscheint ein Menü mit der Adresse, funktioniert das Füllen schon, und A verlegt es nur in die Leiste. Dasselbe in einer App mit Adressformular. Erscheint nichts, in den Android-Einstellungen nach „Autofill“ suchen und nachsehen, welcher Dienst gewählt ist und ob dort eine Adresse gespeichert ist.

## Umsetzung A und B zusammen

A und B schließen sich nicht aus. A ist die Anzeige, B eine mögliche Quelle:

- **A** zeigt in der Leiste die Vorschläge des Autofill-Dienstes, der in Android gerade gewählt ist. Das kann Google, Samsung Pass, ein Passwortmanager oder später Satz selbst sein.
- **B** ist ein Autofill-Dienst in der Satz-App. Er wirkt nur, wenn er in den Android-Einstellungen als Autofill-Dienst gewählt ist. Welcher Dienst aktiv ist, entscheidet Android, nicht Satz; die App kann es nur anzeigen und dorthin verlinken (`Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE`).

Einstellungen in der App (A unter Vorhersage › Beim Tippen, B später unter „Persönliche Angaben“):

| Einstellung | Standard | Wirkung |
|---|---|---|
| Autofill in der Leiste (A) | an | Satz fordert Inline-Vorschläge an und zeigt sie als Chips. Aus: Android zeigt sie wie heute als Menü am Feld. |
| Satz als Autofill-Dienst (B) | aus (Android-Wahl) | Zeile mit Status „aktiv“ / „nicht aktiv“ und Knopf zur Android-Auswahl. Davor ein klarer Hinweis: Satz ersetzt dann Google, Samsung Pass oder den Passwortmanager beim Ausfüllen in Apps; Satz füllt selbst nie Passwörter. |
| Meine Angaben (B) | leer | Profil zum Eingeben, Ändern und Löschen. |

A speichert nichts und hat deshalb nur seinen eigenen Schalter; im Privatmodus fordert Satz keine Inline-Vorschläge an. B hängt zusätzlich am Schalter „Persönliche Angaben lernen“ (`learnEntries`, PR #69): Ist er aus, liefert der Satz-Dienst nichts.

### Datenmodell für B (vor Umsetzung festgelegt)

- **Was:** genau ein Profil mit den Feldern Vorname, Nachname, Firma, Straße, Hausnummer, Adresszusatz, PLZ, Ort, Land, E-Mail-Adresse, Telefonnummer. Jedes Feld optional, höchstens 120 Zeichen. Mehrere Profile (privat, Arbeit) erst später und nur mit eigener Freigabe.
- **Woher:** nur vom Nutzer in den Einstellungen eingegeben. Nichts wird aus Formularen oder dem Tippen in das Profil übernommen. Ein späteres „In Satz speichern?“ nach dem Absenden eines Formulars (`SaveInfo`) bräuchte eine eigene Freigabe.
- **Wo:** eigene Datei `profile.v1` im Vault, AES-GCM mit dem Vault-Schlüssel wie `entries.v1`, kein Backup (`allowBackup=false` gilt weiter). Keine Kopie in `SharedPreferences`, keine Logs, keine Debug-Ausgaben.
- **Löschen:** „Meine Angaben löschen“ in den Einstellungen und mit „Alles Gelernte löschen“. Ausschalten von „Persönliche Angaben lernen“ sperrt die Nutzung, löscht aber nicht (wie bei `entries.v1`).
- **Was der Dienst von fremden Apps liest:** bei jeder Anfrage nur die Feldbeschreibung (Autofill-Hinweise, HTML-`autocomplete`, Feldart, Beschriftung) im Arbeitsspeicher, um Felder zuzuordnen. Feldinhalte fremder Apps werden nie gelesen, gespeichert oder geloggt. `onSaveRequest` wird nicht angeboten (kein `SaveInfo`).
- **Passwörter:** Felder mit Passwort-Feldart oder Hinweis `password`, `newPassword`, `oneTimeCode` oder Kreditkarte werden nie gefüllt und lassen den ganzen Datensatz für dieses Feld leer. Satz ist kein Passwortmanager und speichert nie Passwörter.
- **Manifest:** `<service android:name="ink.satz.SatzAutofill" android:permission="android.permission.BIND_AUTOFILL_SERVICE" android:exported="true">` mit `intent-filter android.service.autofill.AutofillService` und `meta-data android.autofill` (verweist auf die Einstellungen). Keine `uses-permission`, keine Netzwerkberechtigung.
- **docs/PRIVACY.md:** Die neue Datenart wird im PR von B dort eingetragen.

### Umsetzung A (PR #70)

- `SatzIME.inlineAutofill()`: Android 11+, Schalter `inlineAutofill` an, kein Passwortfeld (Text- und Zahlen-Passwort, dazu Platzhaltertext mit Passwort/Kennwort/PIN, denn die Autofill-Hinweise eines Felds sieht die Tastatur nicht), kein Inkognito-Feld (`IME_FLAG_NO_PERSONALIZED_LEARNING`), kein Privatmodus. Sonst keine Anfrage, und Android zeigt sein Menü am Feld.
- `Board.autofillRequest()`: eine Darstellungsangabe (Chip 48×32 dp bis ¾ Bildschirmbreite×36 dp), höchstens 6 Vorschläge. Der Stil wird als Bundle im Format von `androidx.autofill.inline` v1 geschrieben (Chip `CTRL` mit 12 dp Rundung wie der Schalter in der Leiste, Titel `INK` 14 sp, Untertitel `MUTED` 12 sp), weil Satz kein AndroidX hat. Ohne gültigen Stil zeichnet Android nichts.
- `Board.autofill()`: Chips des Dienstes, angeheftete zuletzt, in einer waagerecht scrollbaren Zeile anstelle der drei Wortvorschläge, neben Werkzeug- und Mikrofonknopf. Neue Wortvorschläge zeichnen die Leiste dahinter nicht neu. Ein leerer Bescheid des Dienstes (der Text passt nicht mehr) bringt die Wortvorschläge zurück; ein neues Feld und das Ausblenden der Tastatur leeren die Chips. Gemerkte Einträge des Felds (#64) stehen seit Issue #77 als gleich geformte Chips hinter denen des Dienstes und folgen dem Tippen; ist Satz selbst der Dienst, fehlt ein Eintrag, den eine Angabe aus „Meine Angaben“ genau wiedergibt (`Profile.shows`, nur Vergleich).
- Anfragen und Zeigen sind getrennt: Satz fragt in Passwort- und Inkognito-Feldern nie an. Hat Android ein Formular aber schon inline begonnen (erst Benutzername, dann Passwort), schickt es die Vorschläge des nächsten Felds ohne neue Anfrage und ohne sein Menü. Satz zeigt sie dort trotzdem nicht (Regel des Maintainers: im Passwortfeld nichts vorschlagen; bis 0.7.3 zeigte Satz sie, nach einem Review-Befund). `SatzIME.chipsAllowed` verwirft Antworten im Passwortfeld und blendet gehaltene Chips aus; Schalter aus und Privatmodus blenden sie überall aus. Kosten (T): Gespeicherte Passwörter erreicht man nach einem Chip im Benutzernamenfeld nur über „Autofill“ im Feldmenü oder die App des Passwortmanagers, denn Android zeigt dann auch sein Menü nicht.
- Android hält den Zeichen-Rückruf eines Vorschlags nur schwach; Satz hält die Vorschläge, solange ihre Chips gezeichnet werden oder sichtbar sind (Review-Befund, passt zum Emulatorbefund „erstes Formular nach Kaltstart ohne Chips“). Ein zweiter Start desselben Felds verwirft laufende Chips nicht mehr. Das Log nennt dazu `response n` (nur Anzahl).
- Chips erscheinen nur, solange mindestens ein nicht angehefteter Vorschlag da ist. Angeheftete (Tresor-Symbol eines Passwortmanagers) filtert Android beim Tippen nie weg; allein würden sie die Wortvorschläge im ganzen Feld verdrängen.
- Jeder Chip behält die Größe, in der der Dienst ihn gezeichnet hat (Android setzt sie als `LayoutParams` der `InlineContentView`); mit WRAP_CONTENT misst er in der Scrollzeile 0 px (Emulator-Befund zu df3df5b). Chips erscheinen einzeln, sobald sie gezeichnet sind. Das Log nennt nur Anzahlen (`SatzAutofill: chips n of m`), nie Inhalte, und schreibt nur nach `adb shell setprop log.tag.SatzAutofill DEBUG` (Emulatorprüfung), im Alltag nie.
- Der Feldschlüssel für „anderes Feld, Chips weg“ besteht aus App, `fieldId`, `fieldName`, Eingabetyp, Hinweistext und Beschriftung, weil Chrome und WebView allen Feldern einer Seite dieselbe `fieldId` geben. Zwei Webfelder ohne jeden Unterschied darin gelten weiter als dasselbe Feld (T).
- Ein Vorschlag, den der Dienst in der Größe nicht zeichnen kann, fällt weg, statt die Tastatur abstürzen zu lassen.

### Umsetzung B

- **Dienst** `SatzAutofill` (Manifest mit `BIND_AUTOFILL_SERVICE`, `res/xml/autofill.xml` mit Inline-Unterstützung). Bei einer Anfrage geht er die Felder der Bildschirmstruktur durch und liest je Feld nur, wie es sich beschreibt: Autofill-Hinweise, HTML-Attribute `type`, `autocomplete`, `name`, `id`, `label`, `placeholder`, `aria-label` und Chromes Feldvorhersagen, dazu Eingabetyp, Hinweistext, View-Id und Inhaltsbeschreibung. Feldinhalte (`getText`, `getAutofillValue`) liest er nie. Antwort ist ein einziger Datensatz für das ganze Formular; jedes Feld zeigt im Menü und als Chip in der Leiste den Wert, den es bekommt. Kein `SaveInfo`, `onSaveRequest` speichert nichts. Ohne Lernen, ohne „Persönliche Angaben lernen“ oder im Privatmodus antwortet der Dienst leer, ebenso in der Satz-App selbst und wenn das Feld im Fokus ein Passwort-, Code- oder unbekanntes Feld ist.
- **Feld-Zuordnung** `ProfileFields.classify`: Reihenfolge Geheimes (Passwort-Feldart oder -Hinweis, Einmalcode, Karte, IBAN, PIN, TAN) → Autofill-Hinweise und `autocomplete` → E-Mail- und Telefon-Feldart → Wörter (deutsch und englisch, Umlaute ausgeschrieben, CamelCase getrennt) → Namens- und Adress-Feldart. Ausgeschlossen bleiben Suche, Gutschein, Nachricht, Benutzername, Geburtsdatum, Bundesland/Region, Stadtteil, Vorwahl, Webadresse und Sicherheitsfragen; Kartenfelder (auch „Name on card“) sind geheim. Kombinierte Beschriftungen bekommen beide Werte („Straße und Hausnummer“, „Vor- und Nachname“, „PLZ / Ort“ → „12345 Musterstadt“, „Name, Vorname“ → „Mustermann, Erika“). „Name“ allein zählt nur ohne weiteres Substantiv („Ihr Name“ ja, „Name der Schule“, „Event name“ nein). `ProfileFields.fill`: Gibt es kein Hausnummernfeld, bekommt das Straßenfeld „Straße Hausnummer“; ein einzelnes Namensfeld bekommt den ganzen Namen.
- **Sicher und unsicher** (nach dem unabhängigen Review von 5f5b73e): Eine Zuordnung aus Autofill-Hinweis, `autocomplete`, Feldart (E-Mail, Telefon, Personenname) oder Chromes Feldvorhersage gilt als sicher und wird im ganzen Formular gefüllt. Eine Zuordnung nur aus Wörtern (Beschriftung, Name, Id) bietet Satz nur im Feld an, das gerade den Fokus hat; der Tipp dort füllt die übrigen unsicheren Felder nicht mit. Ein falscher Wert in einem Feld, das man nicht ansieht, wiegt schwerer als ein leeres.
- **Seit 10.12.2026** mehrere E-Mail-Adressen und Telefonnummern, das Feld Weitere Vornamen und Vorschläge aus gemerkten Einträgen. Das Datenmodell oben („genau ein Profil“, „nichts aus dem Tippen“) gilt mit diesen Änderungen.
- **Profil** `Profile` (`profile.v1`, AES-GCM mit dem Vault-Schlüssel, eigener Schreib-Thread). Felder wie im Datenmodell, höchstens 120 Zeichen, Leerraum zusammengefasst. Sind alle Felder leer, wird die Datei gelöscht. Eine unlesbare Datei bleibt unangetastet: Änderungen warten, nur „Meine Angaben löschen“ entfernt sie. Schlägt das Schreiben fehl, sagt die Seite das („Die letzte Änderung ließ sich nicht speichern“).
- **Abweichung vom Datenmodell:** Das Profil wird nicht mit „Gelernte Wörter und Wortverbindungen löschen“ gelöscht, sondern nur auf seiner eigenen Seite. Es ist nichts Gelerntes, sondern von Hand eingegeben wie das Wörterbuch und die Kürzel, die dort ebenfalls bleiben; mit den gelernten Wörtern zu verschwinden, wäre ein überraschender Datenverlust. Abschalten über „Persönliche Angaben lernen“ bleibt wie festgelegt.
- **Einstellungen:** Seite „Meine Angaben“ (Vorhersage und Lernen sowie Datenschutz › Gespeichert, beide mit Anzahl der ausgefüllten Felder). Eine Zeile je Feld mit Bearbeiten-Dialog (ohne Autofill und ohne Lernen der Tastatur), Status „Satz als Autofill-Dienst“ mit Wechsel über `ACTION_REQUEST_SET_AUTOFILL_SERVICE` bzw. Abwählen per `disableAutofillServices()`, Hinweis zur Verdrängung von Google und Samsung Pass, Löschen-Knopf. Die Seite ist wie die Diagnose vor Bildschirmfotos geschützt (`FLAG_SECURE`). Der Chip des Dienstes öffnet sie über seine Herkunftsangabe.
- **Desktop-Prüfung** `memory_bench.py profile` (`ProfileChecks.java`): Feld-Zuordnung auf Formularen aus Android-Hinweisen, deutschen und englischen Webformularen mit und ohne `autocomplete`, Chromes Feldvorhersagen und App-Feldern nur mit Hinweistext; Werte je Formular; Speicher, Verschlüsselung, Löschen und unlesbare Datei. Die Formulare sind zusammen mit den Regeln entstanden, also ein Entwicklungs- und kein zurückgehaltenes Set. Test ist die unabhängige Probe des Reviewers (61 Beschriftungen ohne `autocomplete`); auf 5f5b73e 40 von 58 eindeutigen richtig, 16 falsche Werte. Danach wurden die Regeln an einem zweiten eigenen Entwicklungsset nachgeschärft, nicht an der Probe.

### Reihenfolge

1. A: `SatzIME` (Anfrage, Antwort, Chips in der Leiste), `method.xml`, Schalter. Emulatorprüfung mit einem kleinen Test-Autofill-Dienst in `app/qa/`.
2. B: `SatzAutofill`, Feld-Erkennung, Profil im Vault, Einstellungsseite. Desktop-Prüfungen der Feld-Zuordnung mit deutschen und englischen Formularbeschriftungen, Emulator mit Chrome („Autofill mit einem anderen Dienst“) und einer App.

## Ungeprüft

- Alles hier ist T (Android-Doku und Code gelesen). Ob auf dem Referenztelefon heute schon ein Autofill-Menü erscheint (U), ob Samsung Pass Inline-Vorschläge liefert (U), wie die Chips ohne AndroidX-Stil aussehen (U), ob Chrome eigene Google-Vorschläge an die Tastatur gibt, solange kein fremder Dienst gewählt ist (U).
