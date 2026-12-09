# tapana.py <tap-label.json> <keys.json> : per video, frames with the preview bubble over s (and h), same detector as verify-pr250/ana.py
import sys,json,subprocess,numpy as np
R=json.load(open(sys.argv[1]));keys=json.load(open(sys.argv[2]));SW,dens=1080,420;W,H=540,1200;s=W/SW
letters={k:v for k,v in keys.items() if len(k)==1 and k.isalpha()}
dp=lambda v:v*dens/160
bh=dp(52)*s;bw=max(np.median([b[2]-b[0] for b in letters.values()])*s,dp(40)*s)
exp={k:(((b[0]+b[2])/2)*s,(b[1]*s+dp(4)*s)-bh/2) for k,b in letters.items()}
top=int(min(b[1] for b in letters.values())*s-bh-10);bot=int(max(b[3] for b in letters.values())*s)
FILL=np.array([48,55,54])
def comps(m):
    h,w=m.shape;c=m[:h//4*4,:w//4*4].reshape(h//4,4,w//4,4).mean(axis=(1,3))>0.5
    lab=np.zeros(c.shape,int);out=[];L=0
    for y,x in zip(*np.nonzero(c)):
        if lab[y,x]:continue
        L+=1;st=[(y,x)];lab[y,x]=L;ys=[];xs=[]
        while st:
            a,b=st.pop();ys.append(a);xs.append(b)
            for u,v in((a+1,b),(a-1,b),(a,b+1),(a,b-1)):
                if 0<=u<c.shape[0] and 0<=v<c.shape[1] and c[u,v] and not lab[u,v]:lab[u,v]=L;st.append((u,v))
        out.append((min(ys)*4,max(ys)*4+4,min(xs)*4,max(xs)*4+4))
    return out
for r in R:
    p=subprocess.Popen(['ffmpeg','-v','error','-i','vid/'+r['video'],'-fps_mode','passthrough','-f','rawvideo','-pix_fmt','rgb24','-'],stdout=subprocess.PIPE)
    seen={};n=0;wrong=0
    while True:
        buf=p.stdout.read(W*H*3)
        if len(buf)<W*H*3:break
        f=np.frombuffer(buf,np.uint8).reshape(H,W,3)[top:bot].astype(int);n+=1
        for y0,y1,x0,x1 in comps(np.abs(f-FILL).max(axis=2)<=8):
            if (y1-y0)>=0.6*bh and (x1-x0)>=0.6*bw and (y1-y0)<=1.5*bh and (x1-x0)<=2.2*bw:
                cx=(x0+x1)/2;cy=(y0+y1)/2+top;k=min(exp,key=lambda k:(exp[k][0]-cx)**2+(exp[k][1]-cy)**2)
                if ((exp[k][0]-cx)**2+(exp[k][1]-cy)**2)**.5<10:seen[k]=seen.get(k,0)+1
                else:wrong+=1
    r.update(frames=n,bubble_frames=seen,bubble_off_position=wrong,s_visible=seen.get('s',0)>0,
             s_typed=(r['field_after'] or '').lower().endswith('s'))
    print(r['mode'],r['rep'],n,seen,wrong,r['field_after'])
out={}
for m in('open','pause','cold'):
    rs=[r for r in R if r['mode']==m];out[m]={'reps':len(rs),'s_typed':sum(r['s_typed'] for r in rs),'preview_visible':sum(r['s_visible'] for r in rs),'preview_not_visible':sum(not r['s_visible'] for r in rs),
        'first_after_install_visible':[r['s_visible'] for r in rs if r['first_after_install']]}
json.dump({'summary':out,'reps':R},open(sys.argv[1].replace('.json','-ana.json'),'w'),indent=1);print(out)
