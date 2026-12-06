# ana.py <video> <keys.json> <screenW> <density> <out.json> : count preview-bubble artefacts per frame
import sys,json,subprocess,numpy as np
vid,kj,SW,dens,outp=sys.argv[1],sys.argv[2],int(sys.argv[3]),int(sys.argv[4]),sys.argv[5]
keys=json.load(open(kj));W,H=540,1200;s=W/SW
letters={k:v for k,v in keys.items() if len(k)==1 and k.isalpha()}
dp=lambda v:v*dens/160
kh=np.median([b[3]-b[1] for b in letters.values()])*s
bh=dp(52)*s;bw=max(np.median([b[2]-b[0] for b in letters.values()])*s,dp(40)*s)
exp={k:(((b[0]+b[2])/2)*s,(b[1]*s+dp(4)*s)-bh/2) for k,b in letters.items()}  # expected bubble centre
top=int(min(b[1] for b in letters.values())*s-bh-10);bot=int(max(b[3] for b in letters.values())*s)
FILL=np.array([48,55,54]);PRESS=np.array([23,33,28])
tapped='hsovqp'
p=subprocess.Popen(['ffmpeg','-v','error','-i',vid,'-fps_mode','passthrough','-f','rawvideo','-pix_fmt','rgb24','-'],stdout=subprocess.PIPE)
frames=[];n=0
def comps(m):
    # 4x4 cells, BFS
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
while True:
    buf=p.stdout.read(W*H*3)
    if len(buf)<W*H*3:break
    f=np.frombuffer(buf,np.uint8).reshape(H,W,3)[top:bot].astype(int)
    fm=(np.abs(f-FILL).max(axis=2)<=8)
    bubbles=[]
    for y0,y1,x0,x1 in comps(fm):
        if (y1-y0)>=0.6*bh and (x1-x0)>=0.6*bw and (y1-y0)<=1.5*bh and (x1-x0)<=2.2*bw:
            cx=(x0+x1)/2;cy=(y0+y1)/2+top
            k=min(exp,key=lambda k:(exp[k][0]-cx)**2+(exp[k][1]-cy)**2);d=((exp[k][0]-cx)**2+(exp[k][1]-cy)**2)**.5
            reg=f[y0:y1,x0:x1].sum(axis=2)>300
            ys=np.linspace(0,reg.shape[0]-1,16).astype(int);xs=np.linspace(0,reg.shape[1]-1,12).astype(int)
            bubbles.append({'key':k,'off':round(float(d),1),'cx':round(cx,1),'cy':round(cy,1),'mask':reg[np.ix_(ys,xs)].astype(np.uint8)})
    pressed=[]
    for k in tapped:
        b=letters[k];y0,y1,x0,x1=int(b[1]*s)-top,int(b[3]*s)-top,int(b[0]*s),int(b[2]*s)
        if y0>=0 and (np.abs(f[y0:y1,x0:x1]-PRESS).max(axis=2)<=6).mean()>0.3:pressed.append(k)
    frames.append({'b':bubbles,'p':pressed});n+=1
# templates: bubbles at a key, mask median over frames
tmpl={}
for k in letters:
    ms=[b['mask'] for fr in frames for b in fr['b'] if b['key']==k and b['off']<10]
    if len(ms)>=3:tmpl[k]=(np.mean(ms,axis=0)>0.5).astype(int)
res={'frames':n,'frames_with_bubble':0,'frames_two_or_more':0,'bubble_off_position':0,'letter_not_matching_place':0,'bubble_without_pressed_key':0,'bubble_not_over_pressed_key':0,'keys_seen':sorted(tmpl),'max_offset_px_video':0,'examples':[]}
for i,fr in enumerate(frames):
    bs=fr['b']
    if not bs:continue
    res['frames_with_bubble']+=1
    if len(bs)>=2:res['frames_two_or_more']+=1;res['examples'].append((i,'two',[b['key'] for b in bs]))
    for b in bs:
        res['max_offset_px_video']=max(res['max_offset_px_video'],b['off'])
        if b['off']>=10:res['bubble_off_position']+=1;res['examples'].append((i,'off',b['key'],b['off']))
        if tmpl:
            dist={k:int(np.abs(t-b['mask']).sum()) for k,t in tmpl.items()};best=min(dist,key=dist.get)
            if best!=b['key'] and b['key'] in dist and dist[best]+8<dist[b['key']] and b['mask'].sum()>5:
                res['letter_not_matching_place']+=1;res['examples'].append((i,'letter',b['key'],best,dist[b['key']],dist[best]))
    if not fr['p']:res['bubble_without_pressed_key']+=1
    elif len(fr['p'])==1 and all(b['key']!=fr['p'][0] for b in bs):res['bubble_not_over_pressed_key']+=1;res['examples'].append((i,'notpressed',[b['key'] for b in bs],fr['p']))
res['examples']=res['examples'][:60]
json.dump(res,open(outp,'w'),indent=1,default=str);print({k:v for k,v in res.items() if k!='examples'})
