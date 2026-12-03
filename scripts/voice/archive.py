"""Satz · builds the speech model archive users download for dictation (satz-voice-parakeet-v3.zip).

Satz has no network permission. The dictation page links to this archive as an asset of the release voice-parakeet-v3
in the public repository; the user downloads it in the browser and picks it in the system file picker. The app
(VoiceModel.java) checks every file against the same pins as app/tools/VOICE-ASSETS.ps1, so this archive only packs
the pinned upstream files, unmodified, with their licence notice. With the same Python and zlib build the archive is byte
identical (fixed order, timestamps, compression level); another zlib (e.g. zlib-ng) gives the same files in a
different archive, which the app accepts the same way.

  python3 -I scripts/voice/archive.py --cache DIR --out FILE    (fetches the pinned files into DIR/voice)
  python3 -I scripts/voice/archive.py --voice DIR --out FILE    (the four files already in DIR, e.g. the local cache)
"""
import argparse,contextlib,re,sys,zipfile
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"release"))
import inputs
NAME="satz-voice-parakeet-v3.zip"

def notice(pins):
    lines=["Satz Keyboard · speech model for offline dictation","",
        "NVIDIA trained Parakeet TDT 0.6B v3. Its weights are licensed under Creative Commons Attribution 4.0 International.",
        "https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3","https://creativecommons.org/licenses/by/4.0/","",
        "The sherpa-onnx project converted and quantized the model. This archive contains its INT8 export, unmodified, at",
        "revision ed5d745623472f97cfc2e6c2916ee248798fc5a8.","https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8","",
        "Open Satz, go to Dictation and choose this file. Satz checks every file against its SHA-256 before using it:",""]
    lines+=[f"{sha}  {name}" for name,sha in pins]
    return ("\n".join(lines)+"\n").encode("utf-8")

def main():
    p=argparse.ArgumentParser();g=p.add_mutually_exclusive_group(required=True)
    g.add_argument("--cache",type=Path);g.add_argument("--voice",type=Path);p.add_argument("--out",type=Path,required=True)
    a=p.parse_args()
    if a.cache:
        with contextlib.redirect_stdout(sys.stderr):inputs.fetch(a.cache,None)  # stdout carries only the key=value result
        src=a.cache/"voice"
    else:src=a.voice
    pins=[(n[6:],sha) for n,url,sha in inputs.pins() if n.startswith("voice/")]
    # The app refuses an entry larger than its pinned size: keep VoiceModel.BYTES in step with the files.
    app=(inputs.ROOT/"app/src/ink/satz/VoiceModel.java").read_text(encoding="utf-8")
    files=re.findall(r'"([\w.-]+)"',re.search(r'FILES=\{([^}]*)\}',app).group(1))
    sizes=[int(x.replace("_","")) for x in re.findall(r'([\d_]+)L',re.search(r'BYTES=\{([^}]*)\}',app).group(1))]
    for name,size in zip(files,sizes):
        if (src/name).stat().st_size!=size:sys.exit(f"VoiceModel.BYTES: {name} is {(src/name).stat().st_size} bytes, not {size}")
    # Small files first: the importer reads the archive once, front to back.
    pins.sort(key=lambda p:(src/p[0]).stat().st_size)
    tmp=a.out.with_name(a.out.name+".part")
    with zipfile.ZipFile(tmp,"w") as z:
        def put(name,data=None,path=None):
            info=zipfile.ZipInfo(name,date_time=(1980,1,1,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;info.external_attr=0o644<<16
            setattr(info,"compress_level" if hasattr(info,"compress_level") else "_compresslevel",9)  # renamed in Python 3.13
            if data is not None:z.writestr(info,data);return
            with open(path,"rb") as f,z.open(info,"w") as dst:
                for chunk in iter(lambda:f.read(1<<20),b""):dst.write(chunk)
        put("NOTICE.txt",notice(pins))
        for name,sha in pins:
            if inputs.sha256(src/name)!=sha:sys.exit(f"{name}: checksum mismatch")
            put(name,path=src/name)
    tmp.replace(a.out)
    print(f"file={a.out.name}\nsha256={inputs.sha256(a.out)}\nsize={a.out.stat().st_size}")
if __name__=="__main__":main()
