#!/usr/bin/env python3
"""Desktop checks of the Undo/Redo history (EditHistoryChecks.java): steps, refusal after app changes, limits, random runs.

EditHistory is plain Java, so this needs only a JDK (no Android stubs). Writes app/everyday/results/edit-history/checks.json.
Evidence level R (desktop), no device.
"""
import json, os, pathlib, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
APP = ROOT / "app"


def main():
    env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="")
    with tempfile.TemporaryDirectory() as tmp:
        subprocess.run(["javac", "-nowarn", "--release", "11", "-encoding", "UTF-8", "-d", tmp,
                        str(APP / "src/ink/satz/EditHistory.java"), str(APP / "everyday/EditHistoryChecks.java")], check=True, env=env)
        out = subprocess.run(["java", "-cp", tmp, "ink.satz.EditHistoryChecks"], capture_output=True, text=True, env=env)
        sys.stderr.write(out.stderr)
    result = json.loads(out.stdout.strip().splitlines()[-1])
    result["commit"] = subprocess.run(["git", "rev-parse", "--short", "HEAD"], cwd=ROOT, capture_output=True, text=True).stdout.strip()
    dest = APP / "everyday/results/edit-history"; dest.mkdir(parents=True, exist_ok=True)
    (dest / "checks.json").write_text(json.dumps(result, indent=1) + "\n")
    print(json.dumps({k: result[k] for k in ("passed", "total", "commit")}))
    sys.exit(out.returncode)


if __name__ == "__main__":
    main()
