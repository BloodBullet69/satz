"""Fixed 32-token specialist scorer for ONNX mobile, checked against the restored Hugging Face model."""
import json
import numpy as np
import torch
from torch import nn
import onnxruntime as rt
from onnxruntime.quantization import quantize_dynamic, QuantType
from data import LAB, RESULTS, WORD, cases
from german import load_model

class FixedScorer(nn.Module):
    def __init__(self,lm):
        super().__init__()
        self.core=lm.model
        self.head=lm.lm_head
        positions=torch.arange(32).view(1,-1)
        cos,sin=self.core.rotary_emb(torch.zeros(1,32,512),positions)
        self.register_buffer("cos",cos[:,None]);self.register_buffer("sin",sin[:,None])
        self.register_buffer("mask",torch.triu(torch.full((32,32),float("-inf")),diagonal=1))
    def projected(self,proj,x):
        return proj(x).view(1,32,8,64).transpose(1,2)
    def rotate(self,x):
        a,b=x.chunk(2,dim=-1)
        return x*self.cos+torch.cat((-b,a),dim=-1)*self.sin
    def forward(self,tokens,last):
        x=self.core.embed_tokens(tokens)
        for block in self.core.layers:
            y=block.input_layernorm(x);att=block.self_attn
            q=self.rotate(self.projected(att.q_proj,y))
            k=self.rotate(self.projected(att.k_proj,y))
            v=self.projected(att.v_proj,y)
            weights=torch.softmax((q@k.transpose(-1,-2))*.125+self.mask,dim=-1)
            y=(weights@v).transpose(1,2).reshape(1,32,512)
            x=x+att.o_proj(y)
            x=x+block.mlp(block.post_attention_layernorm(x))
        return self.head(self.core.norm(torch.index_select(x,1,last)))[:,0]

def main():
    torch.set_num_threads(2)
    sp,model=load_model()
    fixed=FixedScorer(model).eval()
    samples=[c for c in cases() if c.group=="de"][:40]
    def inputs(ctx):
        ids=[sp.bos_id()]+sp.encode(ctx)[-31:]
        return torch.tensor([ids+[0]*(32-len(ids))]),torch.tensor([len(ids)-1])
    out=LAB/"de33-static.onnx";quant=LAB/"de33-int8.onnx"
    with torch.inference_mode():
        for c in samples[:8]:
            tokens,last=inputs(c.context)
            expected=model(tokens[:,:last.item()+1]).logits[:,-1]
            torch.testing.assert_close(fixed(tokens,last),expected,rtol=3e-4,atol=2e-4)
        torch.onnx.export(fixed,inputs("Wir treffen uns"),str(out),input_names=["tokens","last"],output_names=["logits"],opset_version=17,dynamo=False,external_data=False)
    quantize_dynamic(str(out),str(quant),op_types_to_quantize=["Gather","MatMul"],weight_type=QuantType.QInt8)
    opts=rt.SessionOptions();opts.intra_op_num_threads=2
    sess=rt.InferenceSession(str(quant),sess_options=opts,providers=["CPUExecutionProvider"])
    matched=0;rows=[]
    for c in samples:
        tokens,last=inputs(c.context)
        result=sess.run(None,{"tokens":tokens.numpy(),"last":last.numpy()})[0]
        with torch.inference_mode():ref=fixed(tokens,last)
        ident=int(result.argmax())
        matched+=int(ref.argmax())==ident
        rows.append(",".join(str(int(v)) for v in tokens[0])+"\t"+str(last.item())+"\t"+str(ident))
    (LAB/"de33-parity.tsv").write_text("\n".join(rows)+"\n",encoding="utf-8")
    (RESULTS/"specialist-export.json").write_text(json.dumps(dict(contexts=len(samples),int8_top1_preserved=matched,fp32_bytes=out.stat().st_size,int8_bytes=quant.stat().st_size),indent=2))
    print("Fixed-window float and quantized exporter checks complete",matched,len(samples))
if __name__=="__main__":main()

