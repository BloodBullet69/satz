"""Compiles SwipeDecoder and SwipeBench and runs the benchmark on emitted step probabilities (train.py --emit).

Usage: python bench.py <emit dir> <split> <out.json> [weights] [bonus per key] [shape weights]
A shape weight needs <split>.trace and centres.tsv in the emit dir (train.py --emit writes them); SWIPE_BENCH_SQUARE=1
takes the mean of the squared distances.
"""
import os
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def main():
    emit, split, out = sys.argv[1:4]
    with tempfile.TemporaryDirectory() as tmp:
        subprocess.run(["javac", "--release", "11", "-encoding", "UTF-8", "-d", tmp, str(ROOT / "app/src/ink/satz/SwipeDecoder.java"), str(ROOT / "app/src/ink/satz/SwipeTrace.java"),
                        str(ROOT / "app/swipe/java/SwipeBench.java")], check=True)
        subprocess.run(["java", "-Xmx2g", "-Dbench.square=" + os.environ.get("SWIPE_BENCH_SQUARE", "0"), "-cp", tmp, "ink.satz.SwipeBench", str(ROOT / "app/assets/lex.pack"), emit, split, out, *sys.argv[4:]], check=True)


if __name__ == "__main__":
    main()
