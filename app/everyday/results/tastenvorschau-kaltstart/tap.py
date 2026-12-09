# tap.py <serial> <label> <apk> <keys.json> : short-tap preview visibility. Fresh install, then 10x "open" (fixture starts, keyboard opens,
# one ~30 ms tap on s after 0.5 s) and 10x "pause" (keyboard open, tap h, 3 s pause, ~30 ms tap on s). One screen video per rep.
import subprocess,sys,time,json,os,struct,re
S,label,apk,kj=sys.argv[1:5];A=os.environ.get('ADB','adb')
env=dict(os.environ,MSYS_NO_PATHCONV='1');W,H=1080,2400;DEV='/dev/input/event2'
def adb(*a):return subprocess.run([A,'-s',S]+list(a),capture_output=True,env=env).stdout.decode('utf-8','replace')
sh=lambda c:adb('shell',c)
K=json.load(open(kj))
ev=lambda t,c,v:struct.pack('<qqHHi',0,0,t,c,v)
os.makedirs(f'tap-{label}',exist_ok=True)
for i,k in enumerate('hs'):
    b=K[k];x=(b[0]+b[2])//2;y=(b[1]+b[3])//2
    open(f'tap-{label}/d{k}','wb').write(ev(3,47,0)+ev(3,57,200+i)+ev(3,53,x*32767//W)+ev(3,54,y*32767//H)+ev(3,58,512)+ev(3,48,5)+ev(1,330,1)+ev(0,0,0))
open(f'tap-{label}/u','wb').write(ev(3,47,0)+ev(3,57,-1)+ev(1,330,0)+ev(0,0,0))
T='cat /data/local/tmp/tk/d%s > '+DEV+'; sleep 0.03; cat /data/local/tmp/tk/u > '+DEV
open(f'tap-{label}/open.sh','w',newline='\n').write('am force-stop ink.satz.test\nsleep 0.5\nam start -W -n ink.satz.test/.Fixture >/dev/null\nsleep 1\nscreenrecord --bit-rate 16000000 --size 540x1200 /data/local/tmp/r.mp4 & P=$!\nsleep 1.5\ninput tap 540 510\nsleep 0.5\n'+(T%'s')+'\nsleep 1\nkill -2 $P; wait $P\n')
open(f'tap-{label}/pause.sh','w',newline='\n').write('screenrecord --bit-rate 16000000 --size 540x1200 /data/local/tmp/r.mp4 & P=$!\nsleep 1.5\n'+(T%'h')+'\nsleep 3\n'+(T%'s')+'\nsleep 1\nkill -2 $P; wait $P\n')
print(adb('uninstall','ink.satz.keyboard').strip(),adb('install',apk).strip()[-20:])
for i in range(6):
    o=subprocess.run([A,'-s',S,'shell','ime','enable','ink.satz.keyboard/ink.satz.SatzIME'],capture_output=True,env=env);
    if b'Unknown' not in o.stdout+o.stderr:break
    time.sleep(2)
sh('ime set ink.satz.keyboard/ink.satz.SatzIME');sh('settings put secure spell_checker_enabled 0');sh('am force-stop ink.satz.test')
for m in('theme-satz-schwarz','key-preview-on'):print(m,re.findall(r'result=.*',adb('shell','am','instrument','-w','-e','mode',m,'ink.satz.test/ink.satz.AppChecks')))
sh('am force-stop ink.satz.test');sh('input keyevent 3');time.sleep(1)
sh('rm -rf /data/local/tmp/tk');adb('push',f'tap-{label}','/data/local/tmp/tk')
def field():
    sh('uiautomator dump /data/local/tmp/f.xml');s=adb('exec-out','cat /data/local/tmp/f.xml')
    m=re.search(r'text="([^"]*)" resource-id="[^"]*" class="android.widget.EditText',s);return m[1] if m else None
R=[]
for mode in('open','pause'):
    for r in range(1,11):
        before=field() if mode=='pause' else ''
        sh(f'sh /data/local/tmp/tk/{mode}.sh');time.sleep(0.5)
        v=f'vid/{label}-{mode}{r}.mp4';adb('pull','/data/local/tmp/r.mp4',v)
        after=field()
        R.append({'mode':mode,'rep':r,'first_after_install':mode=='open' and r==1,'field_before':before,'field_after':after,'video':os.path.basename(v)})
        print(R[-1],flush=True)
        if mode=='open':time.sleep(0.5)
json.dump(R,open(f'tap-{label}.json','w'),indent=1)
