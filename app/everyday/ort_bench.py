"""Latency of the prediction worker under CPU load for variants of the ONNX Runtime session (Predictor.enableNeural).

Background: release 0.7.1 noted that under CPU load the context p95 rose from 2.0 to 5.8 ms on the desktop because the
intra-op worker of ONNX Runtime keeps spinning on a core after context.onnx has run, while Predictor.context() still
computes (docs/releases/0.7.1.md, results/personal-bench/load/). This bench compares session settings on identical
input with the app's own Java classes (OrtLatency.java):

  base     the session options of the baseline commit, unchanged
  nospin   intra-op pool of 2 threads, session.intra_op.allow_spinning=0 (workers block instead of spinning)
  single   intra-op pool of 1 thread: the model runs on the calling thread, there is no worker to spin
  work     the working tree as it is (the candidate)

Input: sentences of UD German GSD test and UD English EWT test (public, hashes in assets.lock.json); the personal memory
is warmed with the first words of the train files of the same treebanks. For every word: context(history) once, then the
strip after every tap at the key centres. Load: N busy loops (default 3 on a 4-core machine). Cadence: a pause before
every word and every tap, so the idle cost of spinning workers shows in the CPU time. Every run is its own JVM, the
variants rotate within a repetition. The script also checks that every variant returns bit-identical scores and strips.

Usage: KEYBOARD_CACHE=... python ort_bench.py [--baseline REF] [--variants base,nospin,single] [--reps 3]
       [--sentences 150] [--loads 0,3] [--gap 0] [--words-memory 20000] out.json
Needs javac/java and the desktop jar com.microsoft.onnxruntime:onnxruntime (same version as the app) in
$KEYBOARD_CACHE/phase2/ort/onnxruntime-<version>.jar. Nothing here is product code.
"""
import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
import tempfile
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(Path(__file__).parent))
CACHE = Path(os.environ.get("KEYBOARD_CACHE", ROOT.parents[0] / "work"))
ORT_VERSION = "1.28.0"  # onnxruntime-android in assets.lock.json
SOURCES = {"de": ("de-test.conllu", "23dec3e3dfe773b1f90f1510a49169a6bd391e940de47606375a43a431fda3cf",
                  "de-train.conllu", "6e573e8c49b35217b94c9c24f163fad6f78796f1ad9fc6aa2dbba411199a7619"),
           "en": ("en-test.conllu", "b837531faddd54f5c89cf5259cfe5306b075556a9ff19b2271393df29c6b02f8",
                  "en-train.conllu", "6fe5692f2e02198262483daba0626efe346dd19f0ce6c3ee7728b08af9b90a9c")}
OPTIONS = "options.setIntraOpNumThreads(2);options.setInterOpNumThreads(1);"
VARIANTS = {
    "nospin": 'options.setIntraOpNumThreads(2);options.setInterOpNumThreads(1);options.addConfigEntry("session.intra_op.allow_spinning","0");',
    "single": "options.setIntraOpNumThreads(1);options.setInterOpNumThreads(1);",
}
JAVA_CLASSES = ("Predictor", "EditorMemory", "SpaceCorrection", "SpaceGate", "FuzzyRepair", "TouchDecoder", "TouchModel",
                "LetterGeometry", "WordMemory", "PracticeSet")
STUBS = {
    "Vault.java": """package ink.satz;
final class Vault {
    static final String ALIAS="bench";
    static javax.crypto.SecretKey key(String alias){return new javax.crypto.spec.SecretKeySpec(new byte[16],"AES");}
    static long day(){return java.time.LocalDate.now().toEpochDay();}
    static String last(String h){int i=h.lastIndexOf(' ');return Predictor.norm(h.substring(i+1));}
}
""",
    "Context.java": "package android.content; public class Context {public android.content.res.AssetManager getAssets(){return new android.content.res.AssetManager();}"
                    "public java.io.File getNoBackupFilesDir(){return new java.io.File(\".\");}}",
    "AssetManager.java": "package android.content.res; public class AssetManager {public java.io.InputStream open(String name)throws java.io.IOException{"
                         "return new java.io.FileInputStream(new java.io.File(System.getProperty(\"bench.assets\",\"app/assets\"),name));}}",
}
LETTERS = re.compile(r"[^\W\d_]", re.UNICODE)


def read(name, digest):
    path = CACHE / name
    if hashlib.sha256(path.read_bytes()).hexdigest() != digest:
        raise ValueError(f"unexpected contents of {path}")
    return path


def sentences(name, digest):
    out, words = [], []
    for line in read(name, digest).read_text(encoding="utf-8").splitlines():
        if not line.strip():
            if words:
                out.append(words)
            words = []
        elif re.match(r"^\d+\t", line):
            form = line.split("\t")[1]
            if LETTERS.search(form):
                words.append(form)
    return out


ROWS = {"de": ("qwertzuiop", "asdfghjkl", "yxcvbnm"), "en": ("qwertyuiop", "asdfghjkl", "zxcvbnm")}
SIDE = (0., .5, 1.45)  # as touch_bench.py: LetterGeometry side weights per row


def centres(lang):
    """Key centres as fractions of the row width and row height, as touch_bench.Geometry and context_bench.py."""
    width, out = len(ROWS[lang][0]), {}
    for r, (letters, side) in enumerate(zip(ROWS[lang], SIDE)):
        unit = width / (len(letters) + 2 * side)
        for i, c in enumerate(letters):
            out[c] = ((side * unit + (i + .5) * unit) / width, .5)
    return out


def taps(word, centre):
    """Taps at the key centres; - for letters typed by long press or off the letter rows."""
    return ";".join(f"{centre[c][0]:.4f},{centre[c][1]:.4f}" if c in centre else "-" for c in word.lower())


def build_input(path, count, memory_words):
    lines = []
    for lang, (test, test_digest, train, train_digest) in SOURCES.items():
        seen = 0
        for words in sentences(train, train_digest):
            for i, w in enumerate(words):
                lines.append(f"L\t{'^' if i == 0 else words[i - 1]}\t{w}")
            seen += len(words)
            if seen >= memory_words // 2:
                break
    for lang, (test, test_digest, train, train_digest) in SOURCES.items():
        centre = centres(lang)
        for words in sentences(test, test_digest)[:count]:
            for i, w in enumerate(words):
                lines.append(f"M\t{lang}\t{' '.join(words[:i])}\t{w}\t{taps(w, centre)}")
    text = "\n".join(lines) + "\n"
    path.write_text(text, encoding="utf-8")
    return hashlib.sha256(text.encode()).hexdigest(), sum(1 for l in lines if l[0] == "M")


def atomic_file():
    """The AtomicFile stub of memory_bench.py, read without importing it (that would need numpy and regex)."""
    import ast
    tree = ast.parse((Path(__file__).parent / "memory_bench.py").read_text(encoding="utf-8"))
    return next(ast.literal_eval(n.value) for n in tree.body if isinstance(n, ast.Assign) and getattr(n.targets[0], "id", "") == "ATOMIC_FILE")


def build(tmp, ref, options):
    """Compiles the harness with the app classes of a commit (ref) or the working tree (None); options replaces the
    session options of Predictor.enableNeural when given."""
    ATOMIC_FILE = atomic_file()
    src = tmp / "src"
    src.mkdir(parents=True)
    for name in JAVA_CLASSES:
        path = f"app/src/ink/satz/{name}.java"
        code = subprocess.run(["git", "show", f"{ref}:{path}"], cwd=ROOT, capture_output=True, check=True).stdout.decode() if ref \
            else (ROOT / path).read_text(encoding="utf-8")
        if name == "Predictor" and options is not None:
            if code.count(OPTIONS) != 1:
                raise ValueError("session options of the baseline not found in Predictor.enableNeural")
            code = code.replace(OPTIONS, options)
        (src / f"{name}.java").write_text(code, encoding="utf-8")
    for name, code in {**STUBS, "AtomicFile.java": ATOMIC_FILE, "OrtLatency.java": (Path(__file__).parent / "OrtLatency.java").read_text(encoding="utf-8")}.items():
        (src / name).write_text(code, encoding="utf-8")
    ort = CACHE / f"phase2/ort/onnxruntime-{ORT_VERSION}.jar"
    subprocess.run(["javac", "--release", "11", "-nowarn", "-encoding", "UTF-8", "-cp", str(ort), "-d", str(tmp / "classes"),
                    *map(str, src.glob("*.java"))], check=True)
    return str(tmp / "classes") + os.pathsep + str(ort)


def percentiles(values):
    v = sorted(values)
    pick = lambda q: round(v[min(len(v) - 1, int(q * len(v)))] / 1e6, 3)
    return dict(n=len(v), p50_ms=pick(.5), p95_ms=pick(.95), p99_ms=pick(.99), max_ms=round(v[-1] / 1e6, 3))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--baseline", default="origin/main")
    parser.add_argument("--variants", default="base,nospin,single")
    parser.add_argument("--reps", type=int, default=3)
    parser.add_argument("--sentences", type=int, default=150, help="test sentences per language")
    parser.add_argument("--loads", default="0,3", help="numbers of busy loops")
    parser.add_argument("--gap", type=int, default=0, help="pause in ms before every word and tap")
    parser.add_argument("--warm", type=int, default=300, help="words that only warm up the JIT")
    parser.add_argument("--words-memory", type=int, default=20000)
    parser.add_argument("out")
    args = parser.parse_args()
    baseline = subprocess.run(["git", "rev-parse", args.baseline], cwd=ROOT, capture_output=True, text=True, check=True).stdout.strip()
    head = subprocess.run(["git", "rev-parse", "HEAD"], cwd=ROOT, capture_output=True, text=True, check=True).stdout.strip()
    dirty = subprocess.run(["git", "status", "--porcelain", "app/src"], cwd=ROOT, capture_output=True, text=True).stdout.strip() != ""
    tmp = Path(tempfile.mkdtemp(prefix="ort-bench-"))
    input_sha, words = build_input(tmp / "input.tsv", args.sentences, args.words_memory)
    names = args.variants.split(",")
    classpaths = {n: build(tmp / n, None if n == "work" else baseline, None if n in ("base", "work") else VARIANTS[n]) for n in names}
    runs = []
    for load in map(int, args.loads.split(",")):
        burners = [subprocess.Popen([sys.executable, "-c", "while True: pass"]) for _ in range(load)]
        try:
            time.sleep(1)
            for rep in range(args.reps):
                for i in range(len(names)):
                    name = names[(i + rep) % len(names)]
                    out = subprocess.run(["java", "-Xmx1g", f"-Dbench.assets={ROOT / 'app/assets'}", "-cp", classpaths[name],
                                          "ink.satz.OrtLatency", str(tmp / "input.tsv"), str(args.gap), str(args.warm), str(tmp / f"mem-{name}")],
                                         cwd=ROOT, capture_output=True, text=True, timeout=3600)
                    if out.returncode != 0:
                        raise RuntimeError(out.stderr[-3000:])
                    r = json.loads(out.stdout.strip().splitlines()[-1])
                    run = dict(variant=name, load=load, rep=rep, words=r["words"], taps=r["taps"],
                               context=percentiles(r["context_ns"]), suggest=percentiles(r["suggest_ns"]),
                               cpu_ms_per_word=round(r["cpu_ns"] / 1e6 / r["words"], 3), wall_s=round(r["wall_ns"] / 1e9, 1),
                               scores_sha256=r["scores_sha256"], strips_sha256=r["strips_sha256"])
                    runs.append(run)
                    print(json.dumps({k: run[k] for k in ("variant", "load", "rep", "cpu_ms_per_word")}), run["context"], run["suggest"], flush=True)
        finally:
            for b in burners:
                b.kill()
    hashes = {(r["scores_sha256"], r["strips_sha256"]) for r in runs}
    summary = {}
    for load in map(int, args.loads.split(",")):
        for name in names:
            sel = [r for r in runs if r["variant"] == name and r["load"] == load]
            summary[f"{name}@{load}"] = dict(
                context_p50=[r["context"]["p50_ms"] for r in sel], context_p95=[r["context"]["p95_ms"] for r in sel],
                context_p99=[r["context"]["p99_ms"] for r in sel], suggest_p50=[r["suggest"]["p50_ms"] for r in sel],
                suggest_p95=[r["suggest"]["p95_ms"] for r in sel], cpu_ms_per_word=[r["cpu_ms_per_word"] for r in sel])
    report = dict(baseline=baseline, head=head, dirty=dirty, ort=ORT_VERSION, cores=os.cpu_count(), gap_ms=args.gap,
                  sentences_per_lang=args.sentences, measured_words=words - args.warm, memory_words=args.words_memory,
                  input_sha256=input_sha, java=subprocess.run(["java", "-version"], capture_output=True, text=True).stderr.splitlines()[-1],
                  bit_identical=len(hashes) == 1, summary=summary, runs=runs)
    Path(args.out).parent.mkdir(parents=True, exist_ok=True)
    Path(args.out).write_text(json.dumps(report, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")
    print("bit identical:", report["bit_identical"])


if __name__ == "__main__":
    main()
