"""Outputs of context.onnx under two ONNX Runtime versions, on identical random histories (0.8.7: 1.23.2 -> 1.28.0).

Each runtime is the desktop jar com.microsoft.onnxruntime:onnxruntime of that version (Maven). The same 3,000 histories
(seed 42, 0-12 word ids of the lexicon range and of the hashed range, as Predictor.sequence builds them) run with the
session options of Predictor.enableNeural; the second run also sets mlas.disable_kleidiai=1 when --kleidiai-off is given.
Reported: rows with bit-identical logits, largest logit and probability difference, rows whose top 5 words agree, and
the mean time per run. Desktop x86 only: ARM kernels differ and are not measured here.
Usage: python ort_compare.py OLD.jar NEW.jar [--kleidiai-off] out.json
"""
import argparse, json, os, pathlib, struct, subprocess, tempfile
import numpy as np

ROOT = pathlib.Path(__file__).resolve().parents[2]
JAVA = r'''
import ai.onnxruntime.*;import java.io.*;import java.nio.*;import java.nio.file.*;import java.util.*;
public class Run{public static void main(String[] a)throws Exception{
 OrtEnvironment env=OrtEnvironment.getEnvironment();OrtSession.SessionOptions o=new OrtSession.SessionOptions();
 o.setIntraOpNumThreads(1);o.setInterOpNumThreads(1);if(a.length>2)o.addConfigEntry("mlas.disable_kleidiai","1");
 OrtSession s=env.createSession(Files.readAllBytes(Paths.get(a[0])),o);
 Random r=new Random(42);int N=3000;DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(a[1])));
 long t0=System.nanoTime();
 for(int k=0;k<N;k++){long[] seq=new long[12];int len=r.nextInt(13);for(int i=12-len;i<12;i++)seq[i]=r.nextInt(10)==0?16384+r.nextInt(2048):2+r.nextInt(16380);
  try(OnnxTensor in=OnnxTensor.createTensor(env,LongBuffer.wrap(seq),new long[]{1,12});OrtSession.Result res=s.run(Collections.singletonMap("history",in))){
   float[] l=((float[][])res.get(0).getValue())[0];if(k==0)out.writeInt(l.length);for(float f:l)out.writeFloat(f);}}
 out.close();System.out.println(env.getVersion()+"\t"+(System.nanoTime()-t0)/1e6/N);}}
'''

def run(jar, tmp, name, off):
    cls = tmp / name; cls.mkdir()
    (tmp / "Run.java").write_text(JAVA)
    subprocess.run(["javac", "-cp", jar, "-d", cls, tmp / "Run.java"], check=True)
    out = tmp / (name + ".bin")
    line = subprocess.check_output(["java", "-cp", os.pathsep.join([str(cls), str(jar)]), "Run", ROOT / "app/assets/context.onnx", out] + (["off"] if off else []), text=True).split()
    b = out.read_bytes(); n = struct.unpack(">i", b[:4])[0]
    return line[0], float(line[1]), np.frombuffer(b[4:], dtype=">f4").astype(np.float64).reshape(-1, n)

def main():
    p = argparse.ArgumentParser(); p.add_argument("old"); p.add_argument("new"); p.add_argument("--kleidiai-off", action="store_true"); p.add_argument("out")
    a = p.parse_args()
    with tempfile.TemporaryDirectory() as t:
        tmp = pathlib.Path(t)
        v0, ms0, x = run(a.old, tmp, "old", False)
        v1, ms1, y = run(a.new, tmp, "new", a.kleidiai_off)
    sm = lambda z: (lambda e: e / e.sum(1, keepdims=True))(np.exp(z[:, 2:] - z[:, 2:].max(1, keepdims=True)))
    top = lambda z: np.argsort(-z[:, 2:], 1)[:, :5]
    res = dict(old=v0, new=v1, new_kleidiai_off=a.kleidiai_off, histories=len(x), seed=42,
               bit_identical_rows=int((x == y).all(1).sum()), max_abs_logit_diff=round(float(np.abs(x - y).max()), 4),
               max_abs_probability_diff=round(float(np.abs(sm(x) - sm(y)).max()), 5), top5_identical_rows=int((top(x) == top(y)).all(1).sum()),
               old_ms_per_run=round(ms0, 3), new_ms_per_run=round(ms1, 3))
    pathlib.Path(a.out).write_text(json.dumps(res, indent=1) + "\n"); print(json.dumps(res))

if __name__ == "__main__":
    main()
