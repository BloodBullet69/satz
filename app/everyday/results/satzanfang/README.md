# Allgemeine Satzanfänge nach Satzende (15.12.2026)

Tabelle `app/assets/starts.txt` (SHA-256 7fcdd1d9…b3551) aus `app/tools/sentence_starts.py`: erstes Wort der
Tatoeba-Sätze in `app/data` mit gerader ID, Namen ausgeschlossen (Wort muss im Satzinneren mindestens zur Hälfte klein
stehen, englisches „I“ ausgenommen), je Sprache die 48 häufigsten.

Messung `check.tsv` (R, `python3 app/tools/sentence_starts.py --check <UD-Testdateien>`): Anteil der Sätze, deren erstes
Wort unter den drei angebotenen steht. Zurückgehalten: Tatoeba ungerade IDs, UD r2.17 en_ewt-ud-test (SHA-256 b837531f…f8)
und de_gsd-ud-test (SHA-256 23dec3e3…cf), beide nur zum Messen, nicht ausgeliefert. Keine Schwelle wurde darauf abgestimmt
(einzige Größe ist die Länge der Tabelle, 48, ohne Einfluss auf die drei Ersten).

| Set | n | Sprache bekannt | gemischt 50/50 |
|---|---|---|---|
| Tatoeba DE ungerade | 17.514 | 24,16 % | 15,94 % |
| Tatoeba EN ungerade | 38.256 | 22,03 % | 18,71 % |
| UD en_ewt test | 1.893 | 19,49 % | 18,65 % |
| UD de_gsd test (Nachrichten) | 886 | 7,90 % | 2,71 % |

Baseline main 28a252c: 0 % (Leiste leer; mit Schalter aus und vorhandenem Wörterbucheintrag kam aus dem allgemeinen
Modell „is, and, has“ für jede Sprache). Kosten: keine falsche Ersetzung möglich (nur Angebot in der Leiste, nie
eingesetzt), Laufzeit etwa 20 µs je Aufruf (R, Desktop-JVM), Tabelle 98 Zeilen, 1,6 KB.
In der App wählt der vorige Satz die Sprache (mittlerer Englisch-Anteil der letzten drei bekannten Wörter aus lang.share);
ohne bekanntes Wort entscheidet das Layout (QWERTZ deutsch, sonst englisch). Im echten Tastaturdienst (CheckSentenceStarts,
Robolectric): „I truly love you. “ → I, The, He; „Ich liebe dich. “ → Ich, Er, Das; leeres Feld bleibt leer.
