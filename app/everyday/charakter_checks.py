#!/usr/bin/env python3
"""Desktop checks of the Charakter logic (CharakterChecks.java): rhythm, tempo, triggers, milestones, levels.

Needs the render cache of app/qa/render (setup.sh: android-all and aapt), compiles the whole app against it and
writes app/everyday/results/charakter/checks.json. Evidence level R (desktop), no device.
"""
import json, os, pathlib, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
APP = ROOT / "app"
CACHE = pathlib.Path(os.environ.get("SATZ_RENDER_CACHE", pathlib.Path.home() / ".cache/satz-render"))


def main():
    aall = CACHE / "lib/android-all-15-robolectric-13954326.jar"
    if not aall.exists():
        sys.exit("render cache missing: run app/qa/render/setup.sh first")
    env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="")
    with tempfile.TemporaryDirectory() as tmp:
        tmp = pathlib.Path(tmp)
        (tmp / "gen").mkdir(); (tmp / "classes").mkdir()
        subprocess.run(["aapt", "package", "-f", "-m", "-J", str(tmp / "gen"), "-M", str(APP / "AndroidManifest.xml"), "-S", str(APP / "res"),
                        "-I", str(CACHE / "aapt/android-all-14-robolectric-10818077.jar")], check=True, env=env)
        files = [str(f) for f in (APP / "src").rglob("*.java") if f.name != "SpeechService.java"]
        files += [str(f) for f in (tmp / "gen").rglob("*.java")]
        stub = tmp / "gen/ink/satz/SpeechService.java"; stub.parent.mkdir(parents=True, exist_ok=True)  # as render.sh writes it
        stub.write_text("package ink.satz; public final class SpeechService extends android.app.Service "
                        "{@Override public android.os.IBinder onBind(android.content.Intent i){return null;}}", encoding="utf-8")
        files += [str(stub), str(APP / "everyday/CharakterChecks.java")]
        cp = os.pathsep.join([str(aall), *(str(j) for j in sorted((CACHE / "lib").glob("*.jar")) if "android-all" not in j.name)])
        subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-proc:none", "-cp", cp, "-d", str(tmp / "classes"), *files],
                       check=True, env=env)
        out = subprocess.run(["java", "-cp", f"{tmp / 'classes'}{os.pathsep}{cp}", "ink.satz.CharakterChecks"], capture_output=True, text=True, env=env)
        sys.stderr.write(out.stderr)
    result = json.loads(out.stdout.strip().splitlines()[-1])
    result["commit"] = subprocess.run(["git", "rev-parse", "--short", "HEAD"], cwd=ROOT, capture_output=True, text=True).stdout.strip()
    dest = APP / "everyday/results/charakter"; dest.mkdir(parents=True, exist_ok=True)
    (dest / "checks.json").write_text(json.dumps(result, indent=1) + "\n")
    print(json.dumps(result))
    sys.exit(out.returncode)


if __name__ == "__main__":
    main()
