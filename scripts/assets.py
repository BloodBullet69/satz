"""Fetch pinned research inputs. Verify every download before making it available."""
import argparse
import hashlib
import json
import os
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"src"))
from data import CACHE, ROOT
def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("--check",action="store_true")
    parser.add_argument("--manifest",type=Path,default=ROOT/"assets.lock.json")
    args=parser.parse_args()
    for asset in json.loads(args.manifest.read_text(encoding="utf-8")):
        path=CACHE/asset["path"]
        if path.exists() and not args.check:
            # A pin that moved (e.g. ONNX Runtime 1.23.2 -> 1.28.0) replaces the old download instead of failing on it.
            with path.open("rb") as f:stale=hashlib.file_digest(f,"sha256").hexdigest()!=asset["sha256"]
            if stale:path.unlink()  # after the file is closed: Windows refuses to delete an open file
        if not path.exists():
            if args.check:raise FileNotFoundError(path)
            path.parent.mkdir(parents=True,exist_ok=True)
            tmp=path.with_suffix(path.suffix+".part")
            subprocess.run(["curl.exe","--fail","--location","--silent","--show-error","--retry","2",asset["url"],"-o",str(tmp)],check=True)
            with tmp.open("rb") as f:actual=hashlib.file_digest(f,"sha256").hexdigest()
            if actual!=asset["sha256"]:raise ValueError(f"Bad checksum for {tmp.name}")
            tmp.replace(path)
        with path.open("rb") as f:actual=hashlib.file_digest(f,"sha256").hexdigest()
        if actual!=asset["sha256"]:raise ValueError(f"Bad checksum for {path.name}")
        if asset.get("extract") and not args.check:
            folder=CACHE/asset["extract"];stamp=folder/".sha256"
            # The extracted folder belongs to one pinned archive: another pin extracts afresh, never over the old files.
            if not (folder/asset["marker"]).exists() or not stamp.exists() or stamp.read_text().strip()!=asset["sha256"]:
                if folder.exists():shutil.rmtree(folder)
                folder.mkdir(parents=True,exist_ok=True)
                with zipfile.ZipFile(path) as archive:archive.extractall(folder)
                stamp.write_text(asset["sha256"])
        print(path.name,"verified")
if __name__=="__main__":main()

