# Einträge lernen: Namen, E-Mail-Adressen, Adressen

Stand 30.11.2026. Wunsch des Eigentümers: Namen, E-Mail-Adressen, Städte und Adressen, die er immer wieder eingibt, lernen und nach ein paar Buchstaben anbieten. Großschreibung unterscheidet wie bei Gboard: großes L bietet den Namen an, kleines l die E-Mail-Adresse. Gespeichert wird erst ab der zweiten Verwendung, und nur unter Zusatzbedingungen, die Tippfehler fernhalten (Eigentümer, 30.11.). Passwortfelder bleiben ausgeschlossen.

## Was gelernt wird

`EntryMemory` hält ganze Einträge je Art:

| Art | Feld (`EditorInfo`) | Schlüssel |
|---|---|---|
| E-Mail | `TYPE_TEXT_VARIATION_EMAIL_ADDRESS`, `WEB_EMAIL_ADDRESS` | ohne Groß/Klein |
| Name | `TYPE_TEXT_VARIATION_PERSON_NAME` | mit Groß/Klein |
| Adresse (Straße, Ort) | `TYPE_TEXT_VARIATION_POSTAL_ADDRESS` | mit Groß/Klein |
| Webadresse | `TYPE_TEXT_VARIATION_URI` | ohne Groß/Klein |

Ein Eintrag ist der ganze Feldinhalt beim Verlassen des Felds, höchstens 120 Zeichen. E-Mail und Webadresse müssen wie eine Adresse aussehen, Namen enthalten keine Ziffern. Aus normalem Text wird nichts als Eintrag gelernt; dort zählt nur ein angenommenes Angebot als weitere Verwendung.

## Bedingungen, bevor ein Eintrag als Text bleibt

- **Eine Verwendung ist ein Tag mit dem Eintrag.** Mehrmals am selben Tag zählt einmal (ein Tippfehler, der beim erneuten Absenden eines Formulars wiederholt wird, ein wieder geöffnetes Feld).
- **Erst ab der zweiten Verwendung**, also am zweiten Tag. Bis dahin steht nur ein Prüfwert in der Datei: SHA-256 über ein zufälliges Salz (in der verschlüsselten Datei), die Art und den Eintrag, auf 16 Byte gekürzt, mit Tag der ersten und der letzten Verwendung und Anzahl der Tage. Ein einmal eingegebener Eintrag ist in der Datei nicht lesbar.
- **Nah an einem gemerkten Eintrag braucht drei Verwendungen** (drei Tage). Höchstens zwei Buchstaben Abstand (Levenshtein) zu einem schon gemerkten Eintrag sieht wie dessen Tippfehler aus. Erreicht die nahe Form ihre drei Tage, ersetzt sie die ältere nur, wenn diese an höchstens zwei Tagen benutzt wurde und seit dem ersten Tag der neuen Form nicht mehr (zuerst gemerktes „gmial“ weicht „gmail“). Wurde die ältere an drei oder mehr Tagen oder nach dem ersten Tag der neuen noch benutzt, bleiben beide (zwei Personen „Jan Weber“ und „Jana Weber“).
- **Verfällt** nach 180 Tagen ohne Verwendung. Höchstens 32 Einträge und 64 Prüfwerte je Art; Platz macht der am längsten unbenutzte (nie der gerade gemerkte).
- **Eigener Schalter** „Persönliche Angaben lernen“ (`learnEntries`, standardmäßig an) unter Wortvorhersage › Lernen: aus, dann lernt und bietet Satz keine Einträge mehr an, gewöhnliche Wörter lernt es weiter.
- **Nie** in Passwortfeldern (sind keine dieser Arten), im Privatmodus, ohne den Schalter `learn`, bei `IME_FLAG_NO_PERSONALIZED_LEARNING` oder in Namens- und Adressfeldern mit `TYPE_TEXT_FLAG_NO_SUGGESTIONS`. Ein Eintrag ist der ganze Feldinhalt samt markiertem Text. Einträge und Prüfwerte verfallen auch, während die Datei geladen bleibt. Ein Feld, in dem der Privatmodus irgendwann an war, lernt nichts mehr, auch wenn er darin wieder ausgeschaltet wird; Angebote kommen dann zurück.
- **Nur der fertige Feldinhalt** zählt, beim wirklichen Verlassen des Felds. Ein Neustart desselben Felds (die App oder Autofill setzt den Text neu) und das Ausblenden der Tastatur übergeben keinen Zwischenstand. Ein Neustart mit anderer Feldart oder anderem Feld (Chrome wechselt so zwischen Formularfeldern, etwa von der E-Mail zum Passwort) gilt als Verlassen.
- **Nur selbst Getipptes** (nach der Emulatorprüfung von PR #75, Entscheidung des Eigentümers vom 01.12.; `EntryMemory.Visit`): Ändert sich der Feldtext, ohne dass Satz in der letzten Sekunde selbst etwas eingegeben hat, kam er von außen (Autofill, die App, eine Webseite); ebenso anderer Text nach einem Neustart desselben Felds, denn Satz startet ein Feld nie neu. Ein so gefülltes Feld zählt nicht, auch nicht nach Korrekturen, bis es wieder leer ist. Ein Inhalt, der beim Betreten schon dastand und unverändert bleibt, zählt ebenfalls nicht. So landen von Autofill eingesetzte Werte, ob von Satz, Google oder Samsung Pass, nicht zusätzlich in den gemerkten Einträgen. Kosten (T): Felder, deren App den Text nach der Eingabe neu setzt, und Eingaben über eine Hardware-Tastatur lernen nichts mehr; tippt man innerhalb einer Sekunde vor dem Ausfüllen, zählt der eingesetzte Wert wie bisher.

Gespeichert in `entries.v1`, AES-GCM mit dem Vault-Schlüssel, eigener Schreib-Thread. Gelöscht mit den gelernten Wörtern, einzeln unter Einstellungen › Gelernte Wörter › Gemerkte Einträge.

## Wo angeboten wird

- **Im Feld seiner Art:** Einträge, die mit dem Feldtext vor dem Cursor beginnen, vorn in der Leiste, höchstens zwei, danach die gewöhnlichen Wortvorschläge. Nicht in Adressfeldern (Eigentümer, 30.11.): dort stehen nur gewöhnliche Wortvorschläge wie in einer normalen Zeile; gemerkte Adressen bleiben für das spätere Ausfüllen ganzer Formulare. Im leeren E-Mail-Feld ohne passenden Eintrag nennt die Leiste „Email field“ statt „Learning off“. Wahl ersetzt den Feldtext vor dem Cursor.
- **Im normalen Text:** ein Eintrag im zweiten Platz, wenn ein neues Wort beginnt (davor Leerzeichen oder Feldanfang): mit Großbuchstaben ein Name ab vier Buchstaben, mit Kleinbuchstaben eine E-Mail-Adresse ab sechs. Eine E-Mail-Adresse, deren erster Wortteil an einem Punkt, Bindestrich oder Unterstrich endet (`louis.beispiel@`), schon sobald dieser Wortteil ganz getippt ist (ab vier Buchstaben), denn das Zeichen beendet das getippte Wort. Das gilt nicht, wenn der Wortteil ein Lexikonwort ist, das meist klein geschrieben wird (`will.`, `ernst.`); dafür bleibt es bei sechs Buchstaben. Wahl ersetzt das Wort; ein Leerzeichen dahinter wird übernommen statt verdoppelt.

Die Tastatur selbst (Board, Leiste) bleibt unverändert; nur der Inhalt der Leiste ändert sich.

## Messung

Vorab festgelegte Grenze: höchstens 1 falsches Angebot je 1.000 Wörter im normalen Text (ein Angebot, während die Schreiberin etwas anderes schreibt). Das ist eine obere Schranke für verdrängte richtige Vorschläge, denn das Angebot nimmt Platz 2 und verdrängt nur Platz 3. Synthetische Einträge je Schreiber (fünf Namen, fünf E-Mail-Adressen aus häufigen deutschen Vor- und Nachnamen, keine echten Personen). `app/everyday/entries_bench.py`, Ergebnisse in `app/everyday/results/entries/`.

| Satz | Regel | Schreiber | Wörter | falsch je 1.000 | davon Name | davon E-Mail | schlechtester Schreiber |
|---|---|---|---|---|---|---|---|
| dev9p tune | ab 3 Buchstaben | 23 | 460.647 | 1,75 | 0,42 | 1,33 | 5,0 |
| dev9p tune | **ab 4 Buchstaben** | 23 | 460.647 | 0,32 | 0,09 | 0,23 | 3,2 |
| dev9p tune | ab 5 Buchstaben | 23 | 460.647 | 0,05 | 0,04 | 0,02 | 0,3 |
| dev9p check | ab 4 Buchstaben | 33 | 661.179 | 0,23 | 0,07 | 0,16 | 1,0 |
| test-entries (einmal) | ab 4 Buchstaben | 20 Eintragssätze | 1.809.780 | 0,26 | 0,15 | 0,11 | 2,0 |

Nach dem Review (zweite Entwurfsrunde, nur tune zum Wählen, check einmal berichtet). Das Review zeigte: E-Mail-Adressen, deren Anfang ein gewöhnliches Wort ist (`schatz@`, `sonne@`), überschreiten ab 4 Buchstaben die Grenze. Gemessen mit härteren synthetischen Sätzen: `wordlike` (Anfang ist ein Wort wie schatz, sonne, weiss, liebe, sommer), `generic` (info@, kontakt@, mail@, hallo@, post@), `single` (Namen aus einem Wort). Namen bleiben ab 4.

| Satz | E-Mail ab | default | wordlike | generic | single |
|---|---|---|---|---|---|
| dev9p tune | 4 | 0,32 | 0,78 | 0,57 | 0,28 |
| dev9p tune | 5 | 0,10 | 0,37 | 0,10 | 0,06 |
| dev9p tune | ganzer erster Wortteil getippt | 0,09 | 0,37 | 0,45 | 0,05 |
| dev9p tune | **6 (gewählt)** | 0,09 | 0,10 | 0,10 | 0,05 |
| dev9p check | 6 | 0,08 | 0,09 | 0,08 | 0,08 |

Falsche Angebote je 1.000 Wörter, Namen und E-Mail zusammen (R, `results/entries/after-review/`). Ab 6 Buchstaben liegen alle Sätze bei höchstens 0,1, der schlechteste Schreiber auf check bei 0,9. Der Held-out `test-entries` ist verbraucht und wurde für diese Runde nicht neu gemessen.

Nach der Emulatorprüfung von 6559fa3 (dritte Entwurfsrunde): Mit „ab 6“ allein erschien `vorname.nachname@` im normalen Text nie, wenn der Vorname kürzer als sechs Buchstaben ist, denn der Punkt beendet das getippte Wort (E). Neu: Zusätzlich wird eine Adresse angeboten, sobald ihr ganzer erster Wortteil getippt ist (ab 4) und danach Punkt, Bindestrich oder Unterstrich folgen. Adressen, deren erster Teil vor `@` oder einer Ziffer endet (`info@`, `schatz12@`), bleiben bei „ab 6“; dort lag die Fehlerquelle der Variante „ganzer erster Wortteil“ oben. Härtester Satz dazu: `wordname`, Vornamen, die zugleich gewöhnliche Wörter sind (ernst., rosa., frank., mark., heide., rose., wolf.).

| Satz | Regel | default | wordlike | generic | single | wordname |
|---|---|---|---|---|---|---|
| dev9p tune | ab 6 | 0,09 | 0,10 | 0,10 | 0,05 | 0,09 |
| dev9p tune | **ab 6 oder erster Wortteil vor . - _ (gewählt)** | 0,09 | 0,10 | 0,10 | 0,05 | 0,33 |
| dev9p check | ab 6 oder erster Wortteil vor . - _ | 0,08 | 0,09 | 0,08 | 0,08 | 0,35 |

Falsche Angebote je 1.000 Wörter (R, `results/entries/separator/`), alle unter der vorab festgelegten Grenze von 1; schlechtester Schreiber auf check 0,9. Nur der absichtlich ungünstige Satz `wordname`, in dem alle fünf Adressen mit einem gewöhnlichen Wort beginnen, steigt auf 0,35.

Das Re-Review von ecd5026 zeigte, dass englische Vornamen, die häufige Wörter sind (`will.`, `gene.`, `hope.`, `mark.`), im englischen Text über die Grenze kämen. Deshalb gilt die Regel mit dem ersten Wortteil nicht, wenn das Getippte ein Lexikonwort ist, das meist klein geschrieben wird (Großschreib-Kennzeichen im Lexikon, `SpaceCorrection.lowercaseWord`). Namen wie louis, paul, jan, lena tragen das Kennzeichen und bleiben angeboten. Gemessen zusätzlich auf englischem Text (UD English-EWT train, dev, 3,5 Mio. Wörter unter 20 Eintragssätzen) mit dem Satz `wordname-en` (will, gene, hope, mark, bill, summer, grant, may, grace, joy, ray, rob, art, pat, guy):

| Text | Regel | default | wordname | wordname-en | wordlike | generic | single |
|---|---|---|---|---|---|---|---|
| EWT (en) | erster Wortteil ohne Sperre | 0,29 | 0,66 | **2,06** | 0,32 | 0,28 | 0,19 |
| EWT (en) | **mit Sperre (gewählt)** | 0,29 | 0,29 | 0,33 | 0,32 | 0,28 | 0,19 |
| EWT (en) | nur ab 6 | | | 0,33 | | | |
| dev9p tune | mit Sperre | 0,09 | 0,10 | 0,09 | 0,10 | 0,10 | 0,05 |
| dev9p check | mit Sperre (einmal) | 0,08 | 0,08 | 0,07 | 0,09 | 0,08 | 0,08 |

Falsche Angebote je 1.000 Wörter (R, `results/entries/guard/`), schlechtester Schreiber höchstens 0,9. Mit der Sperre liegen alle Sätze auf dem Niveau von „ab 6“. Preis: `will.smith@` oder `ernst.weber@` erscheinen im Text erst ab sechs Buchstaben, also praktisch nicht; im E-Mail-Feld weiterhin sofort.

Ab 3 Buchstaben verfehlt die Grenze (vor allem kleine Wörter wie „fin…“ gegen „finn.…@“), ab 4 hält sie auf tune, check und dem einmal gemessenen Held-out (R). Gewählt auf tune: ab 4. Ab 5 wäre noch seltener falsch, bietet aber später an; die Grenze verlangt es nicht. Held-out: GermEval-2018 training (Tweets), registriert vor der Messung als `test-entries`, jetzt verbraucht.

Desktop-Prüfungen des Speichers: `memory_bench.py entries`, 32 von 32 bestanden (R), darunter `expire_while_loaded`, `expired_check_is_first_use`, `first_part_offers`, `similar_names_used_after_kept`, `right_form_replaces_earlier_typo`, `similar_both_used_kept`, `full_list_takes_new`, `check_values_drop_oldest`, `first_use_not_in_file`, `same_day_twice_not_kept`, `same_day_counts_once`, `close_entry_needs_three`, `once_given_not_in_file`, `forget`, `expire`, `caps_entries`. Die App kompiliert gegen android-all (K).

## Ungeprüft

- Emulator geprüft (E, `app/everyday/results/entries/emulator-6559fa3/`, `emulator-e1f598b/`): E-Mail-Feld über Tage, Chrome-Login, Autofill, ausgeblendete Tastatur, Passwortfeld, Entfernen, Angebote im Text. Nicht im Emulator: Namens- und Adressfelder (Chrome kennzeichnet sie nicht), Privatmodus, Verfall und Obergrenzen (nur Desktop), Latenz (U).
- Ob Apps ihre Felder richtig als Name, Adresse oder E-Mail kennzeichnen (U). Felder ohne Kennzeichnung lernen nichts.
- Telefon (U).
