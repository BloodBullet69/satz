# cold-tap.py <serial> <label> <apk> <keys.json> <n> : n x (reinstall, preview on, open the field, tap s ~30 ms as soon as the keyboard is shown)
import subprocess,sys,time,json,os,struct,re
S,label,apk,kj,N=sys.argv[1:6];A=os.environ.get('ADB','adb')
env=dict(os.environ,MSYS_NO_PATHCONV='1');W,H=1080,2400;DEV='/dev/input/event2'
def adb(*a):return subprocess.run([A,'-s',S]+list(a),capture_output=True,env=env).stdout.decode('utf-8','replace')
sh=lambda c:adb('shell',c)
K=json.load(open(kj));b=K['s'];x=(b[0]+b[2])//2;y=(b[1]+b[3])//2
ev=lambda t,c,v:struct.pack('<qqHHi',0,0,t,c,v);d=f'cold-{label}';os.makedirs(d,exist_ok=True)
open(f'{d}/ds','wb').write(ev(3,47,0)+ev(3,57,300)+ev(3,53,x*32767//W)+ev(3,54,y*32767//H)+ev(3,58,512)+ev(3,48,5)+ev(1,330,1)+ev(0,0,0))
open(f'{d}/u','wb').write(ev(3,47,0)+ev(3,57,-1)+ev(1,330,0)+ev(0,0,0))
open(f'{d}/open.sh','w',newline='\n').write('screenrecord --bit-rate 16000000 --size 540x1200 /data/local/tmp/r.mp4 & P=$!\nsleep 1.5\ninput tap 540 510\n'
 'i=0; until dumpsys window InputMethod | grep -q isVisible=true; do i=$((i+1)); [ $i -gt 60 ] && break; done\nsleep '+os.environ.get('DELAY','0')+'\n'
 'cat /data/local/tmp/tk/ds > '+DEV+'; sleep 0.03; cat /data/local/tmp/tk/u > '+DEV+'\necho polls=$i\nsleep 1\nkill -2 $P; wait $P\n')
R=[]
for r in range(1,int(N)+1):
    inst='skipped'
    if not os.environ.get('NOINSTALL'):adb('uninstall','ink.satz.keyboard');inst=adb('install',apk).strip()[-8:]
    for i in range(6):
        o=subprocess.run([A,'-s',S,'shell','ime','enable','ink.satz.keyboard/ink.satz.SatzIME'],capture_output=True,env=env)
        if b'Unknown' not in o.stdout+o.stderr:break
        time.sleep(2)
    sh('ime set ink.satz.keyboard/ink.satz.SatzIME');sh('am force-stop ink.satz.test')
    for m in('theme-satz-schwarz','key-preview-on'):adb('shell','am','instrument','-w','-e','mode',m,'ink.satz.test/ink.satz.AppChecks')
    sh('am force-stop ink.satz.keyboard');sh('ime set ink.satz.keyboard/ink.satz.SatzIME')  # fresh IME process, as after an install
    sh('am force-stop ink.satz.test');sh('rm -rf /data/local/tmp/tk');adb('push',f'{d}','/data/local/tmp/tk')
    sh('am start -W -n ink.satz.test/.Fixture');time.sleep(1)
    out=sh('sh /data/local/tmp/tk/open.sh');time.sleep(0.5)
    v=f'{label}-cold{r}.mp4';adb('pull','/data/local/tmp/r.mp4',f'vid/{v}')
    sh('uiautomator dump /data/local/tmp/f.xml');s=adb('exec-out','cat /data/local/tmp/f.xml')
    m=re.search(r'text="([^"]*)" resource-id="[^"]*" class="android.widget.EditText',s)
    R.append({'mode':'cold','rep':r,'first_after_install':True,'install':inst,'polls':out.strip(),'field_before':'','field_after':m[1] if m else None,'video':v});print(R[-1],flush=True)
json.dump(R,open(f'cold-{label}.json','w'),indent=1)
