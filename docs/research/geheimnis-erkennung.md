# Geheimnisse beim Lernen erkennen (Plan F3)

Stand 16.12.2026. Verschärfende Lernregel: sie nimmt nur weg, was gelernt würde, und lernt nichts Neues.

## Regel

`SecretShape` (app/src/ink/satz/SecretShape.java) sperrt beim Lernen nur Formen mit harter Struktur:

| Form | Erkennung |
|---|---|
| IBAN | 2 Buchstaben, 2 Ziffern, 11–30 Zeichen, Prüfsumme mod 97 = 1; als ganzer Eintrag auch mit Leerzeichen oder Bindestrichen, mitten im Text in gedruckten Vierergruppen |
| Kartennummer | 13–19 Ziffern, beginnt mit 2–6, Luhn-Prüfziffer gültig; mitten im Text am Stück oder in ihren Gruppen (4-4-4-4 bis 4-4-4-4-3, Amex 4-6-5) mit einer Trennerart; andere Ziffernfolgen (Telefon, Bestellnummern) werden nicht geprüft |
| JWT | `eyJ…` mit drei Base64url-Teilen |
| Dienst-Schlüssel | feste Präfixe (Stripe `sk_live_`, `sk-…`, GitHub `ghp_`/`github_pat_`, GitLab `glpat-`, Slack `xox?-`, AWS `AKIA`, Google `AIza`) |
| Hex | 32 oder mehr Hex-Zeichen mit Ziffern und Buchstaben |
| Token | 20 oder mehr Zeichen aus `A–Z a–z 0–9 + / = _ -`, mit Ziffer, Groß- und Kleinbuchstabe und häufigem Zeichenartwechsel (mindestens ein Drittel der Stellen) |
| Buchstabensalat | nur ASCII-Buchstaben, mindestens 16, mindestens 4 Großbuchstaben nach dem ersten, Wechsel Groß/Klein an mindestens 2 von 5 Stellen, zwei Großbuchstaben in Folge und ein einzelner Kleinbuchstabe zwischen Großbuchstaben (Camel-Case wie „iPhoneProMaxUltraPlusEdition“ hat beides nie) |

Eingehängt in `Vault.observe` (gelernte Wörter), `WordMemory.observe` (Zählgedächtnis) und `EntryMemory.observe` (gemerkte Einträge; Namen, Post- und Webadressen werden an `/ ? & = # : ; , . @` und Leerraum zerlegt und jedes Teil geprüft; E-Mail-Adressen sind ausgenommen). Ein Geheimnis wird auch nicht als Kontext des nächsten Worts gelernt: `SatzIME.appendLearningCue` beginnt danach neu (geprüft vor der Normalisierung, die die Groß- und Kleinschreibung verlöre), und `Vault.observe` sowie `WordMemory.observe` verwerfen einen geheimen Kontext zusätzlich (Befund aus dem Review). Bereits gemerkte Einträge bleiben unverändert und lassen sich weiter einzeln löschen (`clean()` bleibt ohne Prüfung, damit `forget` sie findet). Die Prüfung speichert und loggt nichts.

Wichtig für die Einordnung: Die Wortlerner nehmen schon heute nur Buchstaben, Apostrophe und Bindestriche an. IBANs, Kartennummern und Schlüssel mit Ziffern konnten dort also nie gelernt werden; für die Wortlerner schließt die Regel nur den Buchstabensalat (z. B. ein von Hand getipptes Passwort ohne Ziffern). Der eigentliche Gewinn liegt bei den gemerkten Einträgen: Adress- und Webadressfelder nahmen bisher auch Ziffern an, etwa einen Link mit `?token=…`.

## Messung (R, `app/everyday/secret_bench.py`)

Fehlalarm = ein Kandidat, den ein Satz-Lerner heute annähme, wird gesperrt.

**dev** (frei zum Abstimmen, Regeln danach in c7f0be9 eingefroren): ganzes Lexikon (229.322 Wörter für die Wortlerner, 235.298 als Eintrag), UD German-GSD und English-EWT train (Tokens und Sätze), handgeschriebene Listen (Produktnamen mit Ziffern wie „iPhone15“, „COVID-19“, „RTX3080“, Adressen, 30 Webadressen, Namen, Binnenmajuskeln). Ergebnis: **1 von 614.354** gesperrt, Lexikon **0**. Der eine Fall ist eine Spotify-Track-ID in einer Webadresse (22 zufällige Zeichen, von einem Token nicht zu unterscheiden). Kennungen in Links, die niemand von Hand tippt (Google-Docs-ID, Commit-Hash), werden gesperrt und getrennt berichtet; ihr Verlust beim Lernen ist harmlos.

**Nach dem Review** (dev, frei): Kontext-Lücke geschlossen, IBAN und Karten mitten im Text ergänzt, Camel-Case-Fehlalarme beseitigt. Erste Fassung der Textsuche sperrte in UD drei legitime Stellen (Amazon-Sitzungsnummer, Telefonnummern, „AK47s was to …“ als IBAN-Lauf); deshalb nur gedruckte Gruppen. Danach dev **1 von 614.372** (wieder nur die Spotify-ID), Buchstabensalat-Erkennung 68 % statt 72 %.

**Held-out test26g** (einmal, gegen c7f0be9, vorab reserviert): MobIE test (DFKI, CC BY 4.0, deutsche Verkehrs-Tweets und -Meldungen) und Taskmaster-3 data_06 User-Turns (englisch), nur gezählt. Ergebnis: **0 von 51.630** gesperrt (Tokens und Texte, beide Lernerarten). EmpiriST war mit reserviert, ist aus der Cloud aber nicht abrufbar und wurde vor dem Lesen gestrichen. Nach den Review-Änderungen einmal als Regressionsprüfung wiederholt, nicht zum Abstimmen: weiter **0 von 51.630** (`test26g-nach-review.json`). Schwäche des Sets: wenige Webadressen; die Aussage für Links stützt sich vor allem auf die handgeschriebene dev-Liste.

**Erkennung** (synthetisch, fester Startwert, zweitrangig): IBAN, Karten (auch mit Leerzeichen oder Bindestrichen), JWT, Schlüssel, Hex je 100 %, Link mit Token 99,5 %, Base64 85,5 % (Teile mit `/` werden zerlegt und sind dann kurz), Buchstabensalat 72 %.

Ziel aus dem Plan (unter 0,1 % Fehlalarme insgesamt und je Gruppe, 0 im Lexikon): insgesamt und im Lexikon erfüllt; je Gruppe **nicht** in der kleinen handgeschriebenen Linkliste (1 von 30 = 3,3 %, eine Spotify-ID). Für Links, Adressen und Ziffernketten ist die Messung dünn (Handlisten mit 22 Adressen, 30 Links, 10 Texten mit Ziffern; das Held-out enthält kaum Links). Die drei getrennt berichteten „Kennungen in Links“ wurden nach dem Blick auf dev aus der Fehlalarm-Summe genommen; mitgezählt wären es 4 von 614.375.

## Grenzen

- Nicht erfasst: Passwörter mit Sonderzeichen („P4ssw0rd…!“), Token unter 20 Zeichen, Base64 mit `/` (wird zerlegt).
- Ein Passwort aus normalen Wörtern („SonnenBlumeHaus“) ist von einem Wort nicht zu unterscheiden und wird gelernt wie bisher; Passwortfelder selbst sind weiter ganz ausgenommen.
- Der Zwischenablage-Verlauf ist kein Lernen und bleibt unverändert (vom System als vertraulich markierte Clips sind dort schon ausgeschlossen). Ob er Clips in Geheimnisform ebenfalls auslassen soll, wäre eine eigene Entscheidung.
