"""Clean swipe through key centres via the emulator's gRPC touch input (8 ms per point, ~12 key widths/s, like TypingTest.swipe)."""
import re, sys, time, glob, os, subprocess, tempfile
sys.path.insert(0, os.environ.get('EMU_GRPC', '.'))  # emulator_controller_pb2(_grpc).py built from the SDK's emulator_controller.proto
import grpc, emulator_controller_pb2 as pb, emulator_controller_pb2_grpc as rpc
ADB = os.environ.get('ADB', 'adb')
DUMP = os.path.join(tempfile.gettempdir(), 'w.xml')
def sh(*a): return subprocess.run([ADB, '-s', 'emulator-5576', *a], capture_output=True, text=True, encoding='utf-8').stdout
def dump():
    sh('shell', 'uiautomator', 'dump', '--windows', '/sdcard/w.xml'); sh('pull', '/sdcard/w.xml', DUMP)
    s = open(DUMP, encoding='utf-8').read(); keys = {}; field = None; strip = []
    for m in re.finditer(r'<node [^>]*>', s):
        n = m.group(0); d = re.search(r'content-desc="([^"]*)', n).group(1)
        if 'EditText' in n: field = re.search(r' text="([^"]*)', n).group(1)
        elif d and 'ink.satz.keyboard' in n:
            b = list(map(int, re.findall(r'\d+', re.search(r'bounds="([^"]*)', n).group(1)))); keys[d] = b
            if d.startswith('Vorschlag '): strip.append(d[10:])
    return keys, field, strip
props = {}
for f in glob.glob(os.path.expandvars('%LOCALAPPDATA%/Temp/avd/running/pid_*.ini')):
    p = dict(l.strip().split('=', 1) for l in open(f) if '=' in l)
    if p.get('port.serial') == '5576': props = p
auth = (('authorization', 'Bearer ' + props['grpc.token']),)
client = rpc.EmulatorControllerStub(grpc.insecure_channel('127.0.0.1:' + props['grpc.port']))
def touch(x, y, pressure):
    client.sendTouch(pb.TouchEvent(touches=[pb.Touch(x=int(round(x)), y=int(round(y)), identifier=0, pressure=pressure)]), metadata=auth, timeout=5)
def swipe(word, keys):
    way = []; last = None
    for c in word:
        r = keys.get(c) or keys.get('aous'['äöüß'.index(c)] if c in 'äöüß' else c)
        p = ((r[0] + r[2]) / 2, (r[1] + r[3]) / 2); pace = (r[2] - r[0]) * .012 * 8
        if last is None: way.append(p)
        else:
            n = max(1, round(((p[0]-last[0])**2 + (p[1]-last[1])**2) ** .5 / pace))
            way += [(last[0] + (p[0]-last[0]) * k / n, last[1] + (p[1]-last[1]) * k / n) for k in range(1, n + 1)]
        last = p
    t0 = time.perf_counter(); late = 0
    for i, p in enumerate(way):
        w = t0 + i * .008 - time.perf_counter()
        if w > 0: time.sleep(w)
        else: late = max(late, -w)
        touch(p[0], p[1], 1)
    touch(way[-1][0], way[-1][1], 0)
    return len(way), round((time.perf_counter() - t0) * 1000), round(late * 1000)
if __name__ == '__main__':
    for word in sys.argv[1:]:
        sh('shell', 'input', 'keycombination', '113', '29'); sh('shell', 'input', 'keyevent', '67'); time.sleep(1.2)
        keys, before, _ = dump()
        if before: print('field not empty:', repr(before)); continue
        pts, ms, late = swipe(word, keys); time.sleep(1.0)
        _, got, strip = dump()
        print(f'{word}\t{got!r}\tstrip={strip}\tpoints={pts}\tswipe_ms={ms}\tmax_late_ms={late}', flush=True)
