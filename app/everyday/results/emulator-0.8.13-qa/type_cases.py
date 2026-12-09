"""Type Shift-swap cases and controls in the QA fixture with real key taps; print JSON lines.
Usage: python type_cases.py <label> [extra]"""
import json, os, sys, time
sys.path.insert(0, os.environ["QA_HELPERS"])  # local adb helpers (q.py: dump/keys/typ/fixture)
from q import *

CASES = [
    ("swap", "Ich warte am Bahnhfo ", "Bahnhof"),
    ("swap", "Das ist die Rechnugn ", "Rechnung"),
    ("swap", "Meine Schwetser kommt ", "Schwester"),
    ("swap", "Im Gatren blüht ", "Garten"),
    ("swap", "Die Regeirung sagt ", "Regierung"),
    ("swap", "Der Komptuer ist ", "Computer"),
    ("control", "Ich treffe Marlies ", "Marlies"),
    ("control", "Das ist Jannik ", "Jannik"),
    ("control", "Wir fahren nach Aachen ", "Aachen"),
    ("control", "Ich mag Kevin ", "Kevin"),
    ("control", "Das Wetter ist ", "Wetter"),
]


EXTRA = [
    ("swap", "Wir brauchen einen Termni ", "Termin"),
    ("swap", "Ich habe Hungre ", "Hunger"),
    ("swap", "Das Fenstre ist ", "Fenster"),
    ("swap", "Meine Mtuter ruft ", "Mutter"),
    ("swap", "Der Urlabu war ", "Urlaub"),
    ("swap", "Das Wochenedne war ", "Wochenende"),
    ("swap", "Ich lese die Zeitnug ", "Zeitung"),
    ("swap", "Wir haben Besuhc ", "Besuch"),
    ("swap", "Die Schlue beginnt ", "Schule"),
    ("swap", "Der Geburtstga ist ", "Geburtstag"),
    ("swap", "Ich suche meine Brlile ", "Brille"),
    ("swap", "Das Wassre ist ", "Wasser"),
    ("control", "Ich treffe Lennart ", "Lennart"),
    ("control", "Das ist Ronja ", "Ronja"),
    ("control", "Wir fahren nach Bottrop ", "Bottrop"),
    ("control", "Ich wohne in Hagen ", "Hagen"),
]


def clear():
    for _ in range(2):
        sh("input keycombination 113 29"); time.sleep(0.3)
        sh("input keyevent 67"); time.sleep(0.3)


def main(label, cases=CASES):
    sh("settings put secure spell_checker_enabled 0")
    ime(); time.sleep(1.5)
    fixture(); time.sleep(1)
    out = []
    for kind, text, want in cases:
        clear(); time.sleep(0.6)
        m = keys()
        m["Space"] = m.get("Space") or m.get("Leertaste")
        m["Shift"] = m.get("Shift") or m.get("Umschalttaste")
        # map umlauts that are on the German layout
        typ(text, m, gap=0.15)
        time.sleep(0.8)
        n = dump()
        got = field(n)
        r = dict(stand=label, kind=kind, typed=text, expected_word=want, field=got,
                 strip=[x["desc"].split(" ", 1)[1] for x in n if x["desc"].startswith(("Vorschlag ", "Suggest "))])
        print(json.dumps(r, ensure_ascii=False), flush=True)
        out.append(r)
    json.dump(out, open(f"typed-{label}.json", "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    sh("settings delete secure spell_checker_enabled")


if __name__ == "__main__":
    extra = len(sys.argv) > 2 and sys.argv[2] == "extra"
    main(sys.argv[1] + ("-extra" if extra else ""), EXTRA if extra else CASES)
