#!/usr/bin/env python3
"""Plan D1, feasibility only: can Satz' dictation model (Parakeet TDT 0.6B v3, the unmodified sherpa-onnx INT8 export the app
imports) recognise names better with a hotword list, and at what cost?

Compares on the same audio: greedy_search (what SpeechService uses today), modified_beam_search without hotwords and
modified_beam_search with a list of HOTWORDS names. Audio is synthetic: sherpa-onnx's Piper voices (thorsten DE, lessac EN)
speak fixed sentences, half with a name, half without (control: does the list harm ordinary text?). No app code changes.

Needs: pip install sherpa-onnx==2.0.3 (the app's version) numpy; in --dir: model/ (satz-voice-parakeet-v3.zip unpacked),
vits-piper-de_DE-thorsten-medium/, vits-piper-en_US-lessac-medium/ (k2-fsa/sherpa-onnx releases, tts-models).
Writes app/everyday/results/d1-hotwords/<name>.json. Evidence level R (desktop CPU, synthetic voices), never G.
"""
import argparse, json, os, pathlib, pickle, re, subprocess, time
import numpy as np, sherpa_onnx

ROOT = pathlib.Path(__file__).resolve().parents[2]

# Names a German or English speaker might dictate; mixed origins, many outside both languages' usual spelling.
NAMES = ["Kierkegaard", "Szczepański", "Wojciechowski", "Nguyen", "Oyelaran", "Häberle", "Tschirner", "Duschl", "Grzegorz",
         "Siobhan", "Aoife", "Niamh", "Saoirse", "Thibault", "Jolanda", "Ruairí", "Xiaoling", "Yusuf", "Özdemir", "Çelik",
         "Kowalczyk", "Brzezinski", "Leutheusser", "Schnarrenberger", "Pfeiffer", "Zoë", "Mareike", "Jannik", "Kjell", "Søren",
         "Ingeborg", "Ottilie", "Wiebke", "Malte", "Hauke", "Imke", "Okonkwo", "Adebayo", "Tanaka", "Nakamura", "Ioana",
         "Radu", "Bogdan", "Dragoș", "Mihăilescu", "Papadopoulos", "Eleftheria", "Giannakis", "Lorenzetti", "Bianchi",
         "Gwendolyn", "Leighton", "Saskia", "Fenja", "Tjark", "Merle", "Kasimir", "Vincenzo", "Ximena", "Itzel"]
DISTRACTORS = ["Abel", "Adrian", "Agnes", "Alma", "Anton", "Arne", "Benedikt", "Bettina", "Carla", "Clemens", "Dagmar", "Dorian",
               "Edda", "Elias", "Emil", "Erik", "Fabian", "Frieda", "Gesa", "Greta", "Hanna", "Helge", "Ida", "Ilka", "Jakob",
               "Jonas", "Karla", "Kilian", "Lara", "Lennart", "Linus", "Lotta", "Magnus", "Mats", "Mila", "Nele", "Nils", "Oskar",
               "Paula", "Pia", "Quentin", "Rosa", "Rune", "Selma", "Stine", "Theo", "Tilda", "Ulf", "Vera", "Wanda", "Yara",
               "Zeno", "Bauer", "Becker", "Hoffmann", "Krüger", "Lehmann", "Neumann", "Schäfer", "Wagner", "Wolf", "Zimmermann",
               "Brooks", "Carter", "Dawson", "Ellis", "Fletcher", "Grant", "Hughes", "Jenkins", "Lawson", "Murphy", "Porter",
               "Reed", "Sutton", "Turner", "Walsh", "Yates", "Rossi", "Ferrari", "Esposito", "Romano", "Kovač", "Horvat",
               "Novak", "Dvořák", "Nowak", "Lewandowski", "Kaminski", "Yilmaz", "Kaya", "Demir", "Şahin", "Aydın", "Arslan",
               "Doğan", "Kılıç", "Petrović", "Jovanović", "Nikolić", "Popescu", "Ionescu", "Dumitru", "Stoica", "Tudor",
               "Constantin", "Georgiou", "Dimitriou", "Andreou", "Sato", "Suzuki", "Takahashi", "Watanabe", "Ito", "Yamamoto",
               "Kobayashi", "Kato", "Yoshida", "Yamada", "Wang", "Li", "Zhang", "Liu", "Chen", "Yang", "Huang", "Zhao", "Wu",
               "Zhou", "Okafor", "Eze", "Nwosu", "Mensah", "Owusu", "Boateng", "Asante", "Diallo", "Traoré", "Keita", "Coulibaly",
               "Fernández", "González", "Rodríguez", "Martínez", "Sánchez", "Pérez", "Gómez", "Díaz", "Hernández", "Muñoz"]
DE = ["Ich treffe morgen {} im Büro.", "Kannst du {} bitte Bescheid sagen?", "Die Rechnung geht an {}.",
      "Heute Abend kommt {} zum Essen.", "Schick die Unterlagen an {}, sie wartet darauf."]
EN = ["I'm meeting {} tomorrow at the office.", "Could you let {} know, please?", "The invoice goes to {}.",
      "{} is coming over for dinner tonight.", "Send the documents to {}, she is waiting for them."]
CONTROL_DE = ["Wir fahren am Wochenende an die Ostsee.", "Der Zug hat heute zwanzig Minuten Verspätung.",
              "Bitte bring noch Milch und Brot mit.", "Das Meeting ist auf Donnerstag verschoben.", "Mir geht es gut, danke der Nachfrage.",
              "Ich rufe dich nach der Arbeit an.", "Kannst du mir den Link noch mal schicken?", "Das Wetter soll morgen besser werden.",
              "Wir sehen uns um halb acht vor dem Kino.", "Die Heizung im Wohnzimmer ist wieder kaputt.", "Ich habe den Schlüssel auf den Tisch gelegt.",
              "Hast du schon die neue Folge gesehen?", "Lass uns das am Telefon besprechen.", "Der Kuchen ist im Kühlschrank.",
              "Ich bin gleich da, nur noch fünf Minuten.", "Die Präsentation ist fast fertig.", "Vergiss nicht, den Müll rauszubringen.",
              "Kommst du am Samstag mit zum Markt?", "Das Paket wurde heute zugestellt.", "Ich brauche noch eine Stunde für den Bericht."]
CONTROL_EN = ["We are driving to the coast this weekend.", "The train is twenty minutes late today.", "Please pick up some milk and bread.",
              "The meeting has been moved to Thursday.", "I'm fine, thanks for asking.", "I'll call you after work.",
              "Can you send me the link again?", "The weather should be better tomorrow.", "See you at half past seven outside the cinema.",
              "The heating in the living room is broken again.", "I put the key on the table.", "Have you seen the new episode yet?",
              "Let's talk about it on the phone.", "The cake is in the fridge.", "I'll be there in five minutes.",
              "The presentation is almost done.", "Don't forget to take out the trash.", "Are you coming to the market on Saturday?",
              "The parcel was delivered today.", "I need another hour for the report."]


def pieces(word, vocab):
    """The name as model tokens, longest match first (the model's SentencePiece table is not shipped; tokens.txt is)."""
    out, s = [], "▁" + word
    while s:
        for n in range(len(s), 0, -1):
            if s[:n] in vocab:
                out.append(s[:n]); s = s[n:]; break
        else:
            return None
    return out


def norm(t):
    return re.sub(r"[^\w\s]", " ", t.lower()).split()


def wer(ref, hyp):
    r, h = norm(ref), norm(hyp)
    d = list(range(len(h) + 1))
    for i in range(1, len(r) + 1):
        prev, d[0] = d[0], i
        for j in range(1, len(h) + 1):
            prev, d[j] = d[j], min(d[j] + 1, d[j - 1] + 1, prev + (r[i - 1] != h[j - 1]))
    return d[len(h)], len(r)


def synth(d, tts):
    cases = []
    for lang, voice, frames, control in (("de", "vits-piper-de_DE-thorsten-medium", DE, CONTROL_DE), ("en", "vits-piper-en_US-lessac-medium", EN, CONTROL_EN)):
        t = tts(voice)
        for i, name in enumerate(NAMES):
            text = frames[i % len(frames)].format(name); au = t.generate(text, sid=0, speed=1.0)
            cases.append(dict(lang=lang, kind="name", name=name, text=text, audio=np.array(au.samples, dtype=np.float32), rate=au.sample_rate))
        for text in control:
            au = t.generate(text, sid=0, speed=1.0)
            cases.append(dict(lang=lang, kind="control", name=None, text=text, audio=np.array(au.samples, dtype=np.float32), rate=au.sample_rate))
    return cases


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--dir", default=os.environ.get("D1_DIR", str(pathlib.Path.home() / "work/d1")))
    ap.add_argument("--score", type=float, default=1.5)
    ap.add_argument("--paths", type=int, default=4)
    ap.add_argument("--name", default="dev")
    ap.add_argument("--synth", action="store_true", help="only speak the sentences into --dir/cases.pkl")
    a = ap.parse_args(); d = pathlib.Path(a.dir); m = d / "model"
    vocab = {l.split()[0] for l in (m / "tokens.txt").read_text(encoding="utf-8").splitlines() if l.strip()}
    hot = d / "hotwords.txt"; unencodable = []
    with hot.open("w", encoding="utf-8") as f:
        for w in NAMES + DISTRACTORS:
            p = pieces(w, vocab)
            if p is None:
                unencodable.append(w)
            else:
                f.write(" ".join(p) + "\n")
    def tts(voice):
        v = d / voice
        cfg = sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(vits=sherpa_onnx.OfflineTtsVitsModelConfig(
            model=str(next(v.glob("*.onnx"))), tokens=str(v / "tokens.txt"), data_dir=str(v / "espeak-ng-data")), num_threads=4))
        return sherpa_onnx.OfflineTts(cfg)
    cache = d / "cases.pkl"
    if a.synth or not cache.exists():
        if not a.synth:
            raise SystemExit("run once with --synth (sherpa-onnx 1.12.x: 2.0.3 no longer speaks Piper voices without a lexicon)")
        cases = synth(d, tts)
        cache.write_bytes(pickle.dumps(cases)); print("synthesised", len(cases)); return
    cases = pickle.loads(cache.read_bytes())
    base = dict(encoder=str(m / "encoder.int8.onnx"), decoder=str(m / "decoder.int8.onnx"), joiner=str(m / "joiner.int8.onnx"),
                tokens=str(m / "tokens.txt"), num_threads=2, model_type="nemo_transducer")
    variants = {"greedy": dict(decoding_method="greedy_search"), "beam": dict(decoding_method="modified_beam_search", max_active_paths=a.paths),
                "beam+hot": dict(decoding_method="modified_beam_search", max_active_paths=a.paths, hotwords_file=str(hot), hotwords_score=a.score)}
    rows = {}
    for vname, extra in variants.items():
        r = sherpa_onnx.OfflineRecognizer.from_transducer(**base, **extra); out = []
        for c in cases:
            s = r.create_stream(); s.accept_waveform(c["rate"], c["audio"]); t0 = time.perf_counter(); r.decode_stream(s)
            out.append(dict(text=s.result.text, ms=(time.perf_counter() - t0) * 1000))
        rows[vname] = out
    summary = {}
    for vname, out in rows.items():
        g = {}
        for c, o in zip(cases, out):
            key = f'{c["lang"]}-{c["kind"]}'; e, n = wer(c["text"], o["text"])
            s = g.setdefault(key, dict(n=0, words=0, errors=0, name_ok=0, ms=[]))
            s["n"] += 1; s["words"] += n; s["errors"] += e; s["ms"].append(o["ms"])
            if c["name"] and c["name"].lower() in o["text"].lower():
                s["name_ok"] += 1
        for s in g.values():
            ms = sorted(s.pop("ms")); s["wer"] = round(s["errors"] / s["words"], 4); s["ms_p50"] = round(ms[len(ms) // 2]); s["ms_p95"] = round(ms[int(len(ms) * .95) - 1])
        summary[vname] = g
    changed = [dict(lang=c["lang"], kind=c["kind"], ref=c["text"], **{v: rows[v][i]["text"] for v in rows})
               for i, c in enumerate(cases) if len({rows[v][i]["text"] for v in rows}) > 1]
    # Text loss: at least two words fewer than said (the worst outcome for dictation, counted apart from WER).
    lost = {v: sum(1 for i, c in enumerate(cases) if len(norm(rows[v][i]["text"])) <= len(norm(c["text"])) - 2) for v in rows}
    res = dict(commit=subprocess.run(["git", "rev-parse", "--short", "HEAD"], cwd=ROOT, capture_output=True, text=True).stdout.strip(),
               sherpa_onnx=sherpa_onnx.__version__, cpu_threads=2, hotwords=len(NAMES) + len(DISTRACTORS) - len(unencodable), unencodable=unencodable,
               score=a.score, max_active_paths=a.paths, summary=summary, lost=lost, changed=changed)
    dest = ROOT / "app/everyday/results/d1-hotwords"; dest.mkdir(parents=True, exist_ok=True)
    (dest / f"{a.name}.json").write_text(json.dumps(res, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")
    print(json.dumps(summary, indent=1)); print("unencodable", unencodable, "changed", len(changed), "lost", lost)


if __name__ == "__main__":
    main()
