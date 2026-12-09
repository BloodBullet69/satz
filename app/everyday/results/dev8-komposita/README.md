## Vor der Auswertung festgelegt

Ziel ist eine Machbarkeitsprüfung für fehlende Umlaute in Wörtern außerhalb von lex.pack. Baseline 35046cd9, dev8, 6000 Zeilen, SHA-256 c72df791728465d53a43986c6b19fa44a7a101cdc177ffec7099eff1c5dc041c. Je 1500 sauber getippte lange Wörter mit Großbuchstaben mitten im Satz aus Deutsch, Englisch und gemischtem Chat, dazu 1500 deutsche Wörter mit entfernten Umlauten. Die Eingaben folgen der Reihenfolge von context_bench.sentences. Die vier Gruppen sind angereichert und bilden keine Alltagshäufigkeit ab.

Hypothese: Wenn die Leertaste verzichtet und das Wort unbekannt ist, kann genau ein Ergebnis aus zwei bekannten Wortteilen mit je mindestens vier Buchstaben und großgeschriebenem Kopf im Lexikon einen fehlenden Umlaut rekonstruieren. Jede gültige Zerlegung der unveränderten Eingabe sperrt die Reparatur. Falsche zusätzliche Ersetzungen schließen eine Übernahme aus. Keine Einzeltexte im Ergebnis.

Erster Lauf: 503 → 722 richtige Reparaturen, 3 → 8 falsche Ersetzungen der beschädigten Wörter. Auf 4500 Kontrollen blieb es bei vier falschen Ersetzungen. Die Variante scheidet aus. Zweite Entwicklungshypothese vor deren Lauf: Auch konkurrierende Umlautformen beider Wortteile gleichzeitig berücksichtigen. Nur bei genau einer möglichen Schreibweise zulassen.

Zweiter Lauf: 726 richtige Reparaturen, vier falsche Ersetzungen unter den beschädigten Wörtern. Die zusätzliche falsche Ersetzung schließt diese Variante aus. Dritter Versuch vor dem Lauf festgelegt: Beide Bestandteile müssen als Nomen im Lexikon markiert sein. Andere gültige Schreibweisen sperren weiterhin den Vorschlag, auch wenn sie diese Bedingung nicht erfüllen.

Dritter Lauf: 503 → 613 richtig, drei falsche Eingriffe auf beiden Seiten, zusätzlich vier falsche Änderungen auf den 4500 Kontrollen auf beiden Seiten. Damit wird allein diese Fassung für den Vergleich auf gbv2 festgelegt. Nur geschlossene Wörter mit Anfangsgroßbuchstaben, 8–24 Zeichen und ohne vorhandenen Umlaut, beide Teile Nomen. Für die Vergleichsmessung folgt auf die bestehende Leertastenentscheidung nur bei Enthaltung der bereits auf dev8 geprüfte Vorschlag. Das ist ein Desktop-Prototyp.

## Vergleich (R)

Nomenpaar-Prototyp a1c5383 gegen 35046cd9, unabhängig von #259. Auf gbv2 438 → 439 von 600 richtigen Reparaturen, alle Zugewinne in der Gruppe fehlender Umlaut. Weiterhin zwölf falsche Änderungen bei Vertippern, auf 448 Kontrollen null. Auf den 574 gbv1-Kontrollen (darunter 76 Namen und 58 englische Wörter in deutschen Sätzen) ebenfalls null zusätzliche falsche Änderungen. Rohtexte bleiben außerhalb der Ergebnisse. Der Vergleich benutzt die Eingaben und rekonstruierten Koordinaten aus #258 und die gbv1-Kontrollen aus #259 auf demselben Fixture-Commit 17d890f7. Die Python-Nachbearbeitung ist keine Android-Implementierung; Latenz, Speicher, APK und echte Editoren sind U. Aus diesem Versuch folgt keine Änderung des App-Verhaltens.

Zum Wiederholen der Entwicklungsprüfung: KEYBOARD_CACHE für touch_space.py verwenden. dev8_compound_umlaut.py zuerst mit --freeze und dann mit --sha256 HASH --out DATEI starten. Für den zweiten bzw. dritten Lauf --both-parts bzw. --noun-pair ergänzen.

## Separater Test für unbekannte Wörter (vor der Auswertung eingefroren)

Prototyp a1c5383 (zwei Nomen), Baseline 35046cd9. Quelldatei de_hdt-ud-test.conllu aus UD German-HDT r2.17, SHA-256 059ba443b6d3a857e6c95ef097a0bb2f6baaac250c0313c2aa7a500034a241ac. Diese Quelldatei war bereits Teil von test2 in space_multi.py. Der neue Vergleich wählt eigene Fälle, schließt die Ziel- und Tippformen der vorausgegangenen Komposita-Entwicklungsprüfung aus und dient ausschließlich zur Prüfung. Er ist kein gänzlich neuer Korpus.

Eingabe-Fingerprint f238f0c59659faa91e0ee42aefd3e4e51efc15bca7cb0d5a995747e15982b517. Geprüft werden korrekt getippte lange, im Lexikon fehlende Nomen (1500) und Eigennamen (420) sowie entfernte Umlaute in 901 Nomen und 21 Eigennamen. Ein Ziel pro Gruppe einmal, mitten im Satz, QWERTZ, Tastenmitten. NOUN bezeichnet ein Substantiv; der Datensatz zeichnet Komposita nicht gesondert aus. Jede zusätzliche falsche Änderung schließt die Fassung aus. Lediglich Summen werden gespeichert.

**Entscheidung nach dem separaten Test (R): Variante verwerfen.** Gegen die Baseline erreicht sie 170 zusätzliche richtige Reparaturen bei Nomen und eine bei einem Eigennamen. Zugleich ersetzt sie einen weiteren korrekt geschriebenen Eigennamen (3 → 4 von 420) und gibt zwei zusätzliche falsche Reparaturen für beschädigte Nomen aus (2 → 4 von 901). Auf den 1500 sauberen Nomen bleibt es bei zehn Fehlern. Damit verfehlt sie das zuvor festgelegte Sicherheitskriterium. Die Regel wurde nicht auf diesem Panel verändert. Der Versuch bleibt ausschließlich ein Messwerkzeug.
