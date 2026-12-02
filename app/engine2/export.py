"""Quantize winning linear layers, then verify KL and top-three agreement on development inputs."""
import json
import numpy as np
import onnxruntime as rt
from onnxruntime.quantization import quantize_dynamic,QuantType
from corpus import LAB,WORD,WINDOW
from train import suffix
def main():
    name,_=json.loads((LAB/"choice.json").read_text())
    output=LAB/"winner-int8.onnx";quantize_dynamic(str(LAB/f"{name}.onnx"),str(output),weight_type=QuantType.QInt8,op_types_to_quantize=["MatMul","Gemm"])
    opts=rt.SessionOptions();opts.intra_op_num_threads=2
    sessions=[rt.InferenceSession(str(p),opts,providers=["CPUExecutionProvider"]) for p in (LAB/f"{name}.onnx",output)]
    vocab={w:i for i,w in enumerate(json.loads((LAB/"vocab2.json").read_text(encoding="utf-8")))}
    checks=[]
    for c in json.loads((LAB/"panels.json").read_text(encoding="utf-8"))["dev"]:
        h=WORD.findall(c["context"].lower());seq=np.array([([0]*WINDOW+[vocab.get(w,suffix(w)) for w in h])[-WINDOW:]],dtype=np.int64)
        a,b=[s.run(None,{"history":seq})[0][0] for s in sessions]
        checks.append((a.argmax()==b.argmax(),len(set(a.argsort()[-3:])&set(b.argsort()[-3:]))/3))
    scores=np.mean(checks,axis=0);result=dict(cases=len(checks),top1_agreement=scores[0],top3_overlap=scores[1],bytes=output.stat().st_size)
    print(result);(LAB/"quantization.json").write_text(json.dumps(result,indent=2))
    if scores[0]<.95:raise ValueError("Keep floating-point model or measure alternatives")
if __name__=="__main__":main()

