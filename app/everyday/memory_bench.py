"""Desktop checks and replay for the personal memory (WordMemory, stage 0 of docs/research/persoenlichkeits-engine.md).

`checks`: counting by origin and field, sentence-start pairs, roundtrip through the encrypted file, no trace of order
in the file, forgetting a word or a pair, renaming, clearing (also while loading), an unreadable file, the one-time
adoption of the learned rows and the caps. `replay`: the writers of one dev9p half (One Million Posts Corpus, see
personal_bench.py) typed into one memory each and into one shared memory: time per observation, size of the file and
of the memory. The text goes to the Java process through a pipe and is never written to disk.

`entries`: the checks of EntryMemory (EntryChecks.java).
`profile`: the checks of the autofill profile and its field matching (ProfileChecks.java).

Usage: KEYBOARD_CACHE=... python memory_bench.py checks|replay|entries|profile [--part tune|check] [--writers N] out.json
Needs android-all (aall/android-all.jar) and onnxruntime classes (phase2/ort/classes.jar) in the cache, as for the
compile check in fuzzy_replay.py.
"""
import argparse
import json
import os
import re
import subprocess
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import personal_bench as pb  # noqa: E402  (writers, stream, norm, LEARNABLE)

ROOT = pb.ROOT
CACHE = pb.CACHE
SRC = ROOT / "app/src/ink/satz"


ATOMIC_FILE = """package android.util;
import java.io.*;
public class AtomicFile {
    private final File base,next;
    public AtomicFile(File base){this.base=base;next=new File(base.getPath()+".new");}
    public File getBaseFile(){return base;}
    public FileOutputStream startWrite()throws IOException{return new FileOutputStream(next);}
    public void finishWrite(FileOutputStream out){try{out.getFD().sync();out.close();if(!next.renameTo(base))throw new IOException("rename");}catch(IOException e){throw new UncheckedIOException(e);}}
    public void failWrite(FileOutputStream out){try{out.close();}catch(IOException ignored){}next.delete();}
    public byte[] readFully()throws IOException{return java.nio.file.Files.readAllBytes(base.toPath());}
    public void delete(){base.delete();next.delete();new File(base.getPath()+".bak").delete();}
}
"""


def build(tmp):
    src = tmp / "src/ink/satz"
    src.mkdir(parents=True)
    refs = {}
    for f in SRC.glob("*.java"):
        text = f.read_text(encoding="utf-8")
        for kind, name in re.findall(r"\bR\.(\w+)\.(\w+)", text):
            refs.setdefault(kind, set()).add(name)
        if f.name != "SpeechService.java":
            (src / f.name).write_text(text, encoding="utf-8")
    # SpeechService needs the speech runtime; the memory does not.
    (src / "SpeechService.java").write_text("package ink.satz;\npublic final class SpeechService extends android.app.Service{public android.os.IBinder onBind(android.content.Intent i){return null;}}\n")
    r = ["package ink.satz.keyboard;\npublic final class R {"]
    n = 0x7f000000
    for kind, names in refs.items():
        r.append(f" public static final class {kind} {{")
        for name in sorted(names):
            n += 1
            r.append(f"  public static final int {name}={n};")
        r.append(" }")
    r.append("}")
    (tmp / "src/ink/satz/keyboard").mkdir()
    (tmp / "src/ink/satz/keyboard/R.java").write_text("\n".join(r) + "\n")
    # android.util.AtomicFile needs native calls on a desktop JVM; this stand-in keeps its contract (write aside, rename).
    (tmp / "src/android/util").mkdir(parents=True)
    (tmp / "src/android/util/AtomicFile.java").write_text(ATOMIC_FILE)
    for name in ("MemoryBench.java", "EntryChecks.java", "ProfileChecks.java"):
        (src / name).write_text((Path(__file__).parent / name).read_text(encoding="utf-8"), encoding="utf-8")
    cp = os.pathsep.join([str(CACHE / "aall/android-all.jar"), str(CACHE / "phase2/ort/classes.jar")])
    subprocess.run(["javac", "--release", "11", "-nowarn", "-encoding", "UTF-8", "-cp", cp, "-d", str(tmp / "classes"),
                    *map(str, (tmp / "src").rglob("*.java"))], check=True)
    return str(tmp / "classes") + os.pathsep + cp


def lines(part, limit, words):
    """cue TAB word per observed word, as SatzIME learns it: cue ^ at a sentence start, empty after other separators."""
    for user in pb.writers(part, words)[:limit] if limit else pb.writers(part, words):
        posts = pb.stream(user, words)
        if posts is None:
            continue
        yield "#"
        count = 0
        for _, _, _, tokens in posts:
            for _, word, history, cue in tokens:
                if not pb.LEARNABLE.fullmatch(word) and not re.fullmatch(r"\w", word):
                    continue
                c = cue.split(" ")[-1] if cue else ("^" if not history else "")
                yield f"{c}\t{word}"
                count += 1
                if count >= words:
                    break
            if count >= words:
                break


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("mode", choices=["checks", "replay", "entries", "profile"])
    parser.add_argument("--part", default="tune", choices=["tune", "check"])
    parser.add_argument("--writers", type=int, default=0)
    parser.add_argument("--words", type=int, default=pb.STREAM_WORDS)
    parser.add_argument("out")
    a = parser.parse_args()
    commit = subprocess.run(["git", "rev-parse", "--short", "HEAD"], cwd=ROOT, capture_output=True, text=True).stdout.strip()
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        cp = build(tmp)
        cmd = ["java", "-Xmx1g", "-cp", cp, "ink.satz.MemoryBench", a.mode, str(tmp / "files")]
        if a.mode == "entries":
            cmd = ["java", "-cp", cp, "ink.satz.EntryChecks", str(tmp / "entries")]
        if a.mode == "profile":
            cmd = ["java", "-cp", cp, "ink.satz.ProfileChecks", str(tmp / "profile")]
        if a.mode in ("checks", "entries", "profile"):
            out = subprocess.run(cmd, capture_output=True, text=True)
        else:
            proc = subprocess.Popen(cmd + ["200000"], stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True, encoding="utf-8")
            for line in lines(a.part, a.writers, a.words):
                proc.stdin.write(line + "\n")
            proc.stdin.close()
            out = subprocess.CompletedProcess(cmd, proc.wait(), proc.stdout.read(), "")
    if out.returncode != 0:
        sys.stderr.write(out.stderr)
        raise SystemExit(out.returncode)
    result = json.loads(out.stdout[out.stdout.index("{"):])
    result.update(commit=commit, mode=a.mode, part=a.part if a.mode == "replay" else None, java=subprocess.run(["java", "-version"], capture_output=True, text=True).stderr.splitlines()[-1])
    Path(a.out).parent.mkdir(parents=True, exist_ok=True)
    Path(a.out).write_text(json.dumps(result, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")
    print(json.dumps(result if a.mode != "replay" else {k: v for k, v in result.items() if k != "per_writer_total_words_pairs_filebytes_plainbytes"}, indent=1))


if __name__ == "__main__":
    main()
