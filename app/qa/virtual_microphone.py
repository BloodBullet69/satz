"""Send pinned public PCM to a token-authenticated local Android SDK emulator."""
import json
import os
from pathlib import Path
import subprocess
import sys
import time

import grpc
from google.protobuf.empty_pb2 import Empty

generated, adb, pcm, output = map(Path, sys.argv[1:])
sys.path.insert(0, str(generated))
import emulator_controller_pb2 as api
import emulator_controller_pb2_grpc as service

serial = "emulator-5580"
def bridge(*args, **kwargs):
    return subprocess.run([adb, "-s", serial, *args], capture_output=True, timeout=15, **kwargs)

if "SatzVoice35" not in bridge("emu", "avd", "name").stdout.decode():
    raise SystemExit("Expected the dedicated SatzVoice35 AVD")
for path in (Path(os.environ["LOCALAPPDATA"])/"Temp/avd/running").glob("pid*.ini"):
    props = dict(line.split("=", 1) for line in path.read_text().splitlines() if "=" in line)
    if props.get("port.serial") == "5580":
        break
else:
    raise RuntimeError("Missing discovery file for the voice AVD")
auth = (("authorization", "Bearer "+props["grpc.token"]),)
channel = grpc.insecure_channel("127.0.0.1:"+str(int(props["grpc.port"])))
client = service.EmulatorControllerStub(channel)
if client.getMicrophoneState(Empty(), metadata=auth, timeout=5).realAudioEnabled:
    raise RuntimeError("Host microphone enabled. This check uses public audio only.")

folder = "/sdcard/Android/data/ink.satz.test/files/"
ready, done = folder+"voice-ready", folder+"voice-done"
if bridge("shell", "test", "-f", ready).returncode == 0:
    raise RuntimeError("Another or stale voice test is present")
audio = (pcm/"voice-de.pcm").read_bytes() + bytes(16000*2*14) + (pcm/"voice-en.pcm").read_bytes() + bytes(16000)
format = api.AudioFormat(samplingRate=16000, format=api.AudioFormat.AUD_FMT_S16,
                         channels=api.AudioFormat.Mono)
def packets():
    for i in range(0, len(audio), 640):
        yield api.AudioPacket(format=format, audio=audio[i:i+640])

ime = "ink.satz.keyboard/ink.satz.SatzIME"
bridge("shell", "ime", "enable", ime, check=True)
bridge("shell", "ime", "set", ime, check=True)
if bridge("shell","settings","get","secure","default_input_method").stdout.decode().strip()!=ime:
    raise RuntimeError("The test IME is not selected")
process = subprocess.Popen([adb, "-s", serial, "shell", "am", "instrument", "-w", "-e", "mode",
                            "voice-public", "ink.satz.test/.TypingTest"], stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
try:
    deadline = time.monotonic()+70
    while bridge("shell", "test", "-f", ready).returncode:
        if time.monotonic()>deadline or process.poll() is not None:
            details=process.stdout.read().decode(errors="replace")[-1400:] if process.poll() is not None else "timeout"
            raise RuntimeError("Test keyboard did not start recording: "+details)
        time.sleep(.2)
    # MODE_UNSPECIFIED follows the emulator's capture clock and applies backpressure.
    injection=client.injectAudio.future(packets(), metadata=auth, timeout=75)
    time.sleep(1.2)
    capture=bridge("exec-out", "screencap", "-p", check=True).stdout
    if capture.startswith(b"\x89PNG"):
        output.with_suffix(".png").write_bytes(capture)
    injection.result(timeout=76)
    bridge("shell", "touch", done, check=True)
    report = process.communicate(timeout=165)[0].decode(errors="replace")
    if "INSTRUMENTATION_CODE: -1" not in report:
        raise RuntimeError(report[-2000:])
    record = json.loads(next(line.split("result=",1)[1] for line in report.splitlines() if line.startswith("INSTRUMENTATION_RESULT: result=")))
    record["virtual_microphone_seconds"] = len(audio)/32000
    output.write_text(json.dumps(record, ensure_ascii=False, indent=2)+"\n", encoding="utf-8")
    print(record)
finally:
    channel.close()
    if process.poll() is None:
        bridge("shell", "am", "force-stop", "ink.satz.test")
        process.terminate()
