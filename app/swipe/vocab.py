"""Which words a swipe can bring (java/SwipeVocab.java with the classes and assets of this checkout): writes a TSV with
word, in_lexicon, available, via_twin, weighted, english_share for every word of a list, or for the whole lexicon.

Usage: python vocab.py <out.tsv> [<words.txt>]     Needs javac/java and $KEYBOARD_CACHE/phase2/ort/classes.jar.
"""
import os
import subprocess
import sys
import tempfile
from pathlib import Path

import replay


def main():
    out = Path(sys.argv[1]).resolve(); words = [str(Path(sys.argv[2]).resolve())] if len(sys.argv) > 2 else []
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp); src = tmp / "src"; src.mkdir()
        for name in replay.CLASSES:
            (src / (name + ".java")).write_bytes((replay.ROOT / replay.base.SRC / (name + ".java")).read_bytes())
        (src / "SwipeVocab.java").write_bytes((replay.ROOT / "app/swipe/java/SwipeVocab.java").read_bytes())
        replay.base.android_stubs(src); replay.base.memory_stubs(src)
        (src / "AssetManager.java").write_text(replay.ASSETS)
        jar = replay.base.CACHE / "phase2/ort/classes.jar"
        subprocess.run(["javac", "--release", "11", "-nowarn", "-encoding", "UTF-8", "-cp", str(jar), "-d", str(tmp / "classes"), *map(str, src.glob("*.java"))], cwd=replay.ROOT, check=True)
        subprocess.run(["java", "-Xmx2g", "-cp", os.pathsep.join(map(str, [tmp / "classes", jar])), "ink.satz.SwipeVocab", str(out), *words], cwd=replay.ROOT, check=True)


if __name__ == "__main__":
    main()
