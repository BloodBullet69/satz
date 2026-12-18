#!/usr/bin/env python3
"""Plan F3: how often SecretShape blocks a legitimate learning candidate, and how often it catches a secret.

dev (free to tune):  the whole lexicon (lex.pack), the tokens and sentences of UD German-GSD and English-EWT train
                     ($KEYBOARD_CACHE/de-train.conllu, en-train.conllu) and the hand-written lists below.
heldout test26g:     MobIE test (CC BY 4.0), Taskmaster-3 data_06 user turns; counted
                     only, examples never kept (--split test26g, once, rules frozen before).
Positives are synthetic (fixed seed): IBANs with a valid check, card numbers with a valid Luhn digit, JWTs, service keys,
hex and base64 tokens, random letter runs. Detection is reported but secondary; the aim is no false alarm.

A candidate counts only where a Satz learner would take it today: word learners take letters, apostrophes and hyphens
(Vault.observe, WordMemory.observe), entries are names, postal and web addresses of 3 to 120 characters (EntryMemory).
Pure Java, no Android: compiles SecretShape.java with SecretBench.java. Writes app/everyday/results/secret-shape/<split>.json.
"""
import base64, hashlib, io, json, os, pathlib, random, re, string, struct, subprocess, sys, tempfile, urllib.request, zipfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
APP = ROOT / "app"
CACHE = pathlib.Path(os.environ.get("KEYBOARD_CACHE", pathlib.Path.home() / "work"))
WORD = re.compile(r"[^\W\d_][^\W\d_’'\-]{1,39}")  # Vault.observe: a letter, then letters, apostrophes, hyphens, 2 to 40

HAND = {
    "products": """iPhone15 iPhone 15 Pro Max COVID-19 SARS-CoV-2 A4 A380 H2O CO2 PS5 Xbox360 Win11 Windows11 MP3 MP4 4K 8K B2B
        IPv6 IPv4 USB-C USB3.2 Wi-Fi6E WLAN-Router S24Ultra GalaxyS26Ultra RTX3080 RTX4090 MacBookPro16 M3Pro i7-12700K
        Ryzen7-5800X3D GPT-4o Claude3 Llama3 BMW-X5 VW-Golf8 ICE4 ICE-T 9-Euro-Ticket 49-Euro-Ticket G7 G20 F1 MS2 HIV-1
        H1N1 Omega-3 B12 D3 5G LTE 2FA OAuth2 HTTP/2 SHA-256 AES-256 UTF-8 ISO-8859-1 DIN-A4 PDF/A JPEG2000 Bluetooth5.3
        NVMe M.2 PCIe4.0 DDR5-6000 1080p 4K60 120Hz 3x 24/7 9to5 4x4 BTW FYI ASAP LOL 2Pac 50Cent Blink-182 U2 Sum41
        Matchbox20 Area51 Route66 Apollo11 Sputnik1 Vitamin-B12 E-Mail-Adresse Kfz-Steuer KW52 Q4 FY2026 H2-Elektrolyseur""".split(),
    "addresses": ["Hauptstraße 12, 10115 Berlin", "Am Markt 3a, 80331 München", "Lindenweg 7, c/o Müller, 50667 Köln",
        "Postfach 10 20 30, 20095 Hamburg", "Flat 4, 221B Baker Street, London NW1 6XE", "1600 Amphitheatre Parkway, Mountain View, CA 94043",
        "Königsallee 92a, 40212 Düsseldorf", "Ringstraße 1-3, 1010 Wien", "Bahnhofstrasse 21, 8001 Zürich", "Rue de Rivoli 99, 75001 Paris",
        "Industriestraße 4-6, Gebäude B, 3. OG, 70565 Stuttgart", "Schloßallee 1, 01067 Dresden", "Unter den Linden 77, 10117 Berlin",
        "350 Fifth Avenue, New York, NY 10118", "10 Downing Street, London SW1A 2AA", "Apt. 5B, 742 Evergreen Terrace, Springfield",
        "Packstation 123, 1234567890, 10115 Berlin", "Postnummer 123456789, Packstation 105, 80335 München", "Musterweg 4 12345 Musterstadt",
        "Kaiser-Wilhelm-Ring 17-21, 50672 Köln", "Straße des 17. Juni 135, 10623 Berlin", "Hafenstraße 1, 18055 Rostock"],
    "urls": ["https://www.youtube.com/watch?v=dQw4w9WgXcQ", "youtu.be/dQw4w9WgXcQ", "https://maps.google.com/?q=52.5200,13.4050",
        "https://www.amazon.de/dp/B08N5WRWNW", "amazon.com/gp/product/B07XJ8C8F5", "https://de.wikipedia.org/wiki/Donaudampfschifffahrt",
        "en.wikipedia.org/wiki/Special:Random", "github.com/torvalds/linux", "https://github.com/onnx/onnx/releases/tag/v1.17.0",
        "https://www.spiegel.de/politik/deutschland/ein-artikel-a-8f3d2c1b-1e2f-4a5b-9c8d-7e6f5a4b3c2d", "tagesschau.de/inland/bundestag-wahl-100.html",
        "https://www.bahn.de/buchung/fahrplan/suche", "https://www.ebay.de/itm/123456789012", "https://www.instagram.com/p/C1a2B3c4D5e/",
        "https://twitter.com/i/status/1734567890123456789", "https://x.com/someone/status/1734567890123456789", "reddit.com/r/de/comments/18abcde/titel_des_posts/",
        "https://www.zeit.de/2026/50/klimapolitik-energiewende", "https://stackoverflow.com/questions/11227809/why-is-processing-a-sorted-array-faster",
        "https://www.chefkoch.de/rezepte/1234561234567890/Kaesespaetzle.html", "https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC",
        "https://www.google.com/search?q=wetter+berlin", "https://duckduckgo.com/?q=satz+keyboard&ia=web", "http://localhost:8080/admin",
        "192.168.178.1", "fritz.box", "https://www.dhl.de/de/privatkunden/pakete-empfangen/verfolgen.html?piececode=00340434161234567890",
        "https://www.idealo.de/preisvergleich/OffersOfProduct/201234567_-galaxy-s24-ultra-samsung.html", "news.ycombinator.com/item?id=38612345",
        "https://www.heise.de/news/Neues-Release-9581234.html", "https://de.linkedin.com/in/max-mustermann-12345678"],
    "names": ["Anna-Lena Müller", "Jean-Luc Picard", "O'Brien", "McDonald", "MacGyver", "DiCaprio", "LeBron James", "Ursula von der Leyen",
        "Karl-Theodor zu Guttenberg", "Hans-Dietrich Genscher", "Zoë Kravitz", "Søren Kierkegaard", "Đoković", "Nguyễn Văn An", "Björn Höcke",
        "Ole Gunnar Solskjær", "Jürgen Klopp", "Ana Ivanović", "Alexandria Ocasio-Cortez", "Sacha Baron Cohen", "deadmau5", "will.i.am"],
    "camelcase": """PowerPoint JavaScript TypeScript YouTube PayPal WhatsApp LinkedIn iPhone MacBook PlayStation SonnenBlumeHaus
        McDonaldsDrive DonaudampfSchiffFahrt BundesLigaTabelle HelloWorldProgram GoogleMapsLink KeinBockMehrHeute
        NetflixUndChill OpenStreetMap ChatGPT StackOverflow DeepL SharePoint OneDrive FaceTime AirPods HomePod
        iPhoneProMaxUltraPlusEdition McDonaldsBurgerKingPizzaHut AbCdEfGhIjKlMnOpQr MeinLieblingsRezeptFürDenSonntag""".split(),
    "with-numbers": ["Ruf mich an unter 0170 1234567", "Tel. +49 151 23456789", "Kundennummer 4711 0815 2342", "Bestellung 302-1234567-8901234",
        "Rechnung Nr. 2026-12-0042", "Flug LH 400 am 23.12.", "Sendungsnummer 00340434161234567890", "PLZ 10115 und 80331",
        "Hausnummer 12 bis 14, 3. Etage", "Version 0.11.5 build 77"],
}
# Ids in web addresses that nobody types by hand: reported apart, not counted as false alarms (flagging them is harmless).
IDS = ["https://docs.google.com/document/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789abcdefg/edit",
       "https://drive.google.com/file/d/1Xy2Zw3Vu4Ts5Rq6Po7Nm8Lk9Ji0HgFeD/view", "https://github.com/onnx/onnx/commit/3f1c2b4a5d6e7f8091a2b3c4d5e6f708192a3b4c"]


def lexicon():
    data, o, out = (APP / "assets/lex.pack").read_bytes(), 4, []
    for _ in range(struct.unpack_from(">i", data, 0)[0]):
        size = struct.unpack_from(">H", data, o)[0]
        w = data[o + 3:o + 3 + size].decode("utf-8")
        out.append(w[:1].upper() + w[1:] if data[o + 2] else w)
        o += 3 + size
    return out


def conllu(path):
    tokens, texts = set(), []
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.startswith("# text = "):
            texts.append(line[9:])
        elif line and line[0].isdigit():
            f = line.split("\t")
            if len(f) > 1 and "-" not in f[0] and "." not in f[0]:
                tokens.add(f[1])
    return sorted(tokens), texts


def rows_for(group, items):
    return list(_rows_for(group, items))


def _rows_for(group, items):
    """Each item as the learners would see it: word learners for single words, entries for everything of 3 to 120 chars."""
    for t in items:
        if WORD.fullmatch(t):
            yield (group + "/word", "word", t)
        if 3 <= len(t) <= 120 and any(c.isalpha() for c in t) and "@" not in t:
            yield (group + "/entry", "entry", t)


def iban(r, country, length, letters=0):
    bban = "".join(r.choice(string.ascii_uppercase) for _ in range(letters)) + "".join(r.choice(string.digits) for _ in range(length - 4 - letters))
    num = "".join(str(int(c, 36)) for c in bban + country + "00")
    return f"{country}{98 - int(num) % 97:02d}{bban}"


def luhn(r, prefix, length):
    body = prefix + "".join(r.choice(string.digits) for _ in range(length - len(prefix) - 1))
    for d in "0123456789":
        s, twice = 0, False
        for c in reversed(body + d):
            v = int(c) * (2 if twice else 1); s += v - 9 if v > 9 else v; twice = not twice
        if s % 10 == 0:
            return body + d


def positives():
    r, out = random.Random(26), []
    b64 = lambda n, alpha=string.ascii_letters + string.digits + "+/": "".join(r.choice(alpha) for _ in range(n))
    url64 = lambda raw: base64.urlsafe_b64encode(raw).decode().rstrip("=")
    for _ in range(200):
        c = r.choice([("DE", 22, 0), ("AT", 20, 0), ("CH", 21, 0), ("GB", 22, 4), ("FR", 27, 0), ("NL", 18, 4)])
        i = iban(r, *c); out += [("iban", i), ("iban-spaced", " ".join(i[k:k + 4] for k in range(0, len(i), 4))),
                                 ("iban-in-text", "Meine IBAN " + " ".join(i[k:k + 4] for k in range(0, len(i), 4)) + " bitte")]
        card = luhn(r, r.choice(["4", "51", "55", "2221", "34", "37"]), r.choice([15, 16]))
        out += [("card", card), ("card-spaced", " ".join(card[k:k + 4] for k in range(0, len(card), 4))), ("card-dashed", "-".join(card[k:k + 4] for k in range(0, len(card), 4))),
                ("card-in-text", "Karte " + " ".join(card[k:k + 4] for k in range(0, len(card), 4)) + " gültig bis 12/28")]
        payload = json.dumps({"sub": str(r.randrange(10 ** 9)), "iat": r.randrange(1_600_000_000, 1_800_000_000)}).encode()
        out.append(("jwt", url64(b'{"alg":"HS256","typ":"JWT"}') + "." + url64(payload) + "." + url64(r.randbytes(32))))
        out += [("key", r.choice(["sk_live_", "pk_test_"]) + b64(24, string.ascii_letters + string.digits)), ("key", "sk-proj-" + b64(48, string.ascii_letters + string.digits + "_-")),
                ("key", "ghp_" + b64(36, string.ascii_letters + string.digits)), ("key", "AKIA" + b64(16, string.ascii_uppercase + string.digits)),
                ("key", "AIza" + b64(35, string.ascii_letters + string.digits + "_-")), ("key", "xoxb-" + "-".join(b64(12, string.digits) for _ in range(2)) + "-" + b64(24, string.ascii_letters + string.digits)),
                ("key", "glpat-" + b64(20, string.ascii_letters + string.digits + "_-"))]
        out += [("hex", r.randbytes(r.choice([16, 20, 32])).hex()), ("base64", base64.b64encode(r.randbytes(r.choice([18, 24, 32]))).decode()),
                ("token-url", "https://example.com/reset?token=" + url64(r.randbytes(24))), ("letters", b64(r.choice([16, 20, 24]), string.ascii_letters))]
    return out


def heldout():
    """test26g: fetched into $KEYBOARD_CACHE/t26/ (once), returns (name, sha256, texts)."""
    d = CACHE / "t26"; d.mkdir(parents=True, exist_ok=True)
    # EmpiriST was reserved too, but its archive is not reachable from the cloud (codeload refuses); left out before reading.
    src = {"mobie.zip": "https://raw.githubusercontent.com/DFKI-NLP/MobIE/master/v1_20210811/ner_conll03_formatted.zip",
           "tm3-06.json": "https://raw.githubusercontent.com/google-research-datasets/Taskmaster/master/TM-3-2020/data/data_06.json"}
    out = []
    for name, url in src.items():
        f = d / name
        if not f.exists():
            f.write_bytes(urllib.request.urlopen(url).read())
        raw = f.read_bytes(); texts = []
        if name == "empirist.zip":
            z = zipfile.ZipFile(io.BytesIO(raw))
            for n in z.namelist():
                if n.endswith(".txt") and "/data/" in n.lower() and "tagged" not in n.lower():
                    texts += [l for l in z.read(n).decode("utf-8", "replace").splitlines() if l.strip() and not l.startswith("<")]
        elif name == "mobie.zip":
            z = zipfile.ZipFile(io.BytesIO(raw))
            for n in z.namelist():
                if n.endswith("test.conll2003"):
                    texts += [l.split()[0] for l in z.read(n).decode("utf-8").splitlines() if l.strip() and not l.startswith("-DOCSTART-")]
        else:
            for conv in json.loads(raw):
                texts += [u["text"] for u in conv.get("utterances", []) if u.get("speaker", "").lower() == "user"]
        out.append((name, hashlib.sha256(raw).hexdigest(), texts))
    return out


def main():
    split = sys.argv[1] if len(sys.argv) > 1 else "dev"
    rows, sources = [], {}
    if split == "dev":
        rows += rows_for("lexicon", lexicon())
        for lang in ("de", "en"):
            tokens, texts = conllu(CACHE / f"{lang}-train.conllu")
            rows += rows_for(f"ud-{lang}-tokens", tokens) + list(rows_for(f"ud-{lang}-sentences", [t for t in texts if len(t) <= 120]))
        for g, items in HAND.items():
            rows += rows_for("hand-" + g, items)
        rows += [("ids-in-urls/entry", "entry", t) for t in IDS]
        rows += [("secret-" + g + "/entry", "entry", t) for g, t in positives()]
        rows += [("secret-letters/word", "word", t) for g, t in positives() if g == "letters"]
    elif split == "test26g":
        for name, sha, texts in heldout():
            sources[name] = sha
            tokens = sorted({w for t in texts for w in t.split()})
            rows += rows_for(f"{name}-tokens", tokens)
            rows += rows_for(f"{name}-texts", [t for t in texts if len(t) <= 120])
    else:
        sys.exit("split: dev or test26g")
    env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="")
    with tempfile.TemporaryDirectory() as tmp:
        tmp = pathlib.Path(tmp)
        (tmp / "in.tsv").write_text("".join(f"{g}\t{m}\t{t.replace(chr(9), ' ')}\n" for g, m, t in rows), encoding="utf-8")
        subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-d", str(tmp), str(APP / "src/ink/satz/SecretShape.java"), str(APP / "everyday/SecretBench.java")], check=True, env=env)
        out = subprocess.run(["java", "-cp", str(tmp), "ink.satz.SecretBench", str(tmp / "in.tsv")], capture_output=True, text=True, check=True, env=env).stdout
    groups = [json.loads(l) for l in out.splitlines()]
    neg = [g for g in groups if not g["group"].startswith(("secret-", "ids-"))]
    total_n, total_f = sum(g["n"] for g in neg), sum(g["flagged"] for g in neg)
    for g in groups:
        g["rate"] = round(g["flagged"] / g["n"], 6) if g["n"] else 0
        if split != "dev" and not g["group"].startswith("secret-"):
            g.pop("examples")  # held-out texts are only counted
    result = {"split": split, "commit": subprocess.run(["git", "rev-parse", "--short", "HEAD"], cwd=ROOT, capture_output=True, text=True).stdout.strip(),
              "dirty": bool(subprocess.run(["git", "status", "--porcelain", "app/src/ink/satz/SecretShape.java"], cwd=ROOT, capture_output=True, text=True).stdout.strip()),
              "sources": sources, "negatives": {"n": total_n, "flagged": total_f, "rate": round(total_f / total_n, 6) if total_n else 0}, "groups": groups}
    dest = APP / "everyday/results/secret-shape"; dest.mkdir(parents=True, exist_ok=True)
    (dest / f"{split}.json").write_text(json.dumps(result, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")
    for g in groups:
        print(f'{g["group"]:32s} {g["flagged"]:6d}/{g["n"]:<7d} {g["rate"]*100:7.3f} %  {g.get("examples", [])[:4]}')
    print("negatives", result["negatives"])


if __name__ == "__main__":
    main()
