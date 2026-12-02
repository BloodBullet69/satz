"""German checkpoint adapter. Preserve the checkpoint's HF tensor names and inverted-space tokenizer."""
import json
import re
import time
import gguf
import numpy as np
import sentencepiece as spm
import torch
from transformers import LlamaConfig, LlamaForCausalLM
from data import LAB, WORD, cases

def load_model():
    reader=gguf.GGUFReader(str(LAB/"de-q8.gguf"))
    tokenizer=spm.SentencePieceProcessor(model_proto=bytes(reader.fields["keyboardlm.ext_tokenizer_data"].contents()))
    config=LlamaConfig(vocab_size=len(tokenizer),hidden_size=512,intermediate_size=1376,num_hidden_layers=8,
        num_attention_heads=8,num_key_value_heads=8,max_position_embeddings=2048,rms_norm_eps=1e-6,
        tie_word_embeddings=True,bos_token_id=2,eos_token_id=3,pad_token_id=0)
    model=LlamaForCausalLM(config)
    weights={t.name:torch.from_numpy(np.array(gguf.quants.dequantize(t.data,t.tensor_type),copy=True)) for t in reader.tensors}
    weights["lm_head.weight"]=weights["model.embed_tokens.weight"]
    model.load_state_dict(weights,strict=True)
    return tokenizer,model.eval()

def main():
    torch.set_num_threads(2)
    sp,model=load_model()
    pieces=[sp.id_to_piece(i) for i in range(len(sp))]
    full={i:p[:-1].lower() for i,p in enumerate(pieces) if p.endswith("▁") and WORD.fullmatch(p[:-1])}
    out={}
    with torch.inference_mode():
        for case in cases():
            t=time.perf_counter()
            ids=[sp.bos_id()]+sp.encode(case.context)[-125:]
            state=model(torch.tensor([ids]),use_cache=True)
            logits=state.logits[0,-1]
            prefix=case.word[:2].lower()
            ranked=sorted((i for i,w in full.items() if w.startswith(prefix)),key=lambda i:-float(logits[i]))
            completed=full[ranked[0]] if ranked else ""
            decoded=""
            for step in range(6):
                token=int(state.logits[0,-1].argmax())
                if token==sp.eos_id():break
                decoded+=pieces[token].replace("▁"," ")
                if step!=5:state=model(torch.tensor([[token]]),past_key_values=state.past_key_values,use_cache=True)
            words=re.match(r"^("+WORD.pattern+r")(?=\s|[.,!?])(?:\s+("+WORD.pattern+r")(?=\s|[.,!?]))?",decoded)
            out[case.id]=dict(words=[w.lower() for w in words.groups() if w] if words else [],
                prefix=completed,ms=(time.perf_counter()-t)*1000)
    (LAB/"de33.json").write_text(json.dumps(out,ensure_ascii=False),encoding="utf-8")
    print(len(out),"German specialist predictions")

if __name__=="__main__":main()

