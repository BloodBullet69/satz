"""Preserve original baseline executable, inference libraries and language pack byte-for-byte."""
from copy import copy
from pathlib import Path
import sys
from zipfile import ZipFile


def copy_payload(original, output):
    with ZipFile(original) as src:
        items = [i for i in src.infolist() if i.filename == "classes.dex" or i.filename.startswith(("assets/", "lib/"))]
        with ZipFile(output, "a") as dst:
            for info in items:
                dst.writestr(copy(info), src.read(info))
        with ZipFile(output) as verified:
            for info in items:
                if src.read(info) != verified.read(info.filename):
                    raise ValueError(f"Baseline mismatch in {info.filename}")


if __name__ == "__main__":
    copy_payload(*map(Path,sys.argv[1:]))

