# gen2.py <keys.json> <W> <H> <n> <down_s> <gap_s> <outdir> [dev] : binary per-key event files + runner script
import json,sys,random,struct,os
k=json.load(open(sys.argv[1]));W,H,n=int(sys.argv[2]),int(sys.argv[3]),int(sys.argv[4]);d,g=sys.argv[5],sys.argv[6];out=sys.argv[7];dev=sys.argv[8] if len(sys.argv)>8 else '/dev/input/event2'
os.makedirs(out,exist_ok=True)
ev=lambda t,c,v:struct.pack('<qqHHi',0,0,t,c,v)
keys=list('hsovqp')+['Space']
for i,c in enumerate(keys):
    b=k[c];x=(b[0]+b[2])//2;y=(b[1]+b[3])//2;X=x*32767//W;Y=y*32767//H
    open(f'{out}/d{i}','wb').write(ev(3,47,0)+ev(3,57,100+i)+ev(3,53,X)+ev(3,54,Y)+ev(3,58,512)+ev(3,48,5)+ev(1,330,1)+ev(0,0,0))
open(f'{out}/u','wb').write(ev(3,47,0)+ev(3,57,-1)+ev(1,330,0)+ev(0,0,0))
rnd=random.Random(250);seq=[];prev=None
for i in range(n):
    if i%7==6:seq.append('Space');prev=None;continue
    c=rnd.choice([x for x in 'hsovqp' if x!=prev]);seq.append(c);prev=c
L=['#!/system/bin/sh','cd /data/local/tmp/kp']
for c in seq:L+=[f'cat d{keys.index(c)} > {dev}',f'sleep {d}',f'cat u > {dev}',f'sleep {g}']
open(f'{out}/t.sh','w',newline='\n').write('\n'.join(L)+'\n')
open(f'{out}/seq.txt','w').write(''.join(' ' if c=='Space' else c for c in seq))
print(len(seq),'taps')
