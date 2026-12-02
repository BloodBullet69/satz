"""Replay the released bilingual prefix prior using only previous decoded taps as input."""
import argparse
from bisect import bisect_left
from collections import Counter, defaultdict
import csv
import json
import math
from pathlib import Path
import struct


def load_mass(pack):
    with pack.open("rb") as stream:
        count, = struct.unpack(">I", stream.read(4))
        words = []
        for _ in range(count):
            size, _ = struct.unpack(">H?", stream.read(3))
            words.append(stream.read(size).decode())
        stream.seek(4 * count, 1)
        cumulative = [0.]
        for weight, in struct.iter_unpack(">f", stream.read(4 * count)):
            cumulative.append(cumulative[-1] + weight)
    def mass(prefix):
        return cumulative[bisect_left(words, prefix + "\uffff")] - cumulative[bisect_left(words, prefix)]
    return mass


def calibration(trials, keys, rows):
    profile = defaultdict(dict)
    for (writer, task, _), trial in trials.items():
        if task not in ("task1", "task2"):
            continue
        prompt = {}
        samples = defaultdict(list)
        used = set()
        for event in sorted(trial, key=lambda event: int(event["timestamp_ms"])):
            pos = int(event["ref_char_index_in_prompt"])
            key = event["ref_char"]
            prompt[pos] = key
            row = next((row for row in rows if key in row), "")
            if not row or pos in used:
                continue
            x, y = float(event["first_frame_touch_x"]), float(event["first_frame_touch_y"])
            geometry = keys[key]
            offset = (x - geometry["key_center_x"]) / geometry["key_width"]
            if abs(offset) <= .75 and abs(y-geometry["key_center_y"]) <= geometry["key_height"]/2:
                samples[key].append(offset)
                used.add(pos)
        signature = tuple(sorted(prompt.items()))
        for key, values in samples.items():
            count, mean, seen = profile[writer].get(key, (0, 0., set()))
            retained, weight = min(count, 512), min(len(values), 8)
            mean = (mean * retained + weight * sum(values)/len(values)) / (retained + weight)
            seen.add(signature)
            profile[writer][key] = retained + weight, mean, seen
    return {(writer, key): max(-.18, min(.18, mean * count/(count+32)))
            for writer, values in profile.items() for key, (count, mean, seen) in values.items()
            if count >= 12 and len(seen) >= 3}


def replay(cache, mass, calibrated):
    keys = json.loads((cache / "keyboard_data.json").read_text())["keys_info"]
    rows = ("qwertyuiop", "asdfghjkl", "zxcvbnm")
    trials = defaultdict(list)
    with (cache / "touch_data.csv").open(newline="", encoding="utf-8") as stream:
        for event in csv.DictReader(stream):
            if calibrated or event["task_id"] in ("task3", "task4"):
                trials[event["participant_id"], event["task_id"], event["trial_id"]].append(event)
    offsets = calibration(trials, keys, rows) if calibrated else {}
    writers = defaultdict(Counter)
    for (writer, task, _), trial in trials.items():
        if task not in ("task3", "task4"):
            continue
        counts = writers[writer]
        prefix = ""
        for event in sorted(trial, key=lambda event: int(event["timestamp_ms"])):
            x = float(event["first_frame_touch_x"])
            y = float(event["first_frame_touch_y"])
            physical = next((name for name, k in keys.items()
                             if abs(x-k["key_center_x"]) <= k["key_width"]/2
                             and abs(y-k["key_center_y"]) <= k["key_height"]/2), None)
            row = next((row for row in rows if physical and physical in row), "")
            answer = physical
            if row:
                dx = (x - keys[physical]["key_center_x"]) / keys[physical]["key_width"]
                step = 1 if dx > 0 else -1
                other = row.index(physical) + step
                if abs(dx) >= .36 and 0 <= other < len(row):
                    neighbor = row[other]
                    total = mass(prefix) if 0 < len(prefix) <= 24 else 0
                    def score(distance, key):
                        probability = mass(prefix + key) / total if total else 1.
                        offset = offsets.get((writer, key), 0.)
                        return -(distance-offset)**2 + .035 * math.log(max(math.exp(-5), probability))
                    if score(dx-step, neighbor) > score(dx, physical):
                        answer = neighbor
            target = event["ref_char"]
            if any(target in row for row in rows):
                counts["taps"] += 1
                counts["static_correct"] += physical == target
                counts["satz_correct"] += answer == target
                counts["rescued"] += answer == target and physical != target
                counts["spoiled"] += answer != target and physical == target
            # The release lacks backspace events. Replay the emitted stream literally.
            prefix = prefix + answer if row else ""
    return dict(total=sum(writers.values(), Counter()), writers=writers)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("cache", type=Path)
    parser.add_argument("--pack", type=Path, default=Path(__file__).resolve().parents[1] / "assets/lex.pack")
    parser.add_argument("--out", type=Path)
    parser.add_argument("--calibrated", action="store_true", help="Use supervised per-writer offsets from the two earlier tasks")
    args = parser.parse_args()
    report = json.dumps(replay(args.cache, load_mass(args.pack), args.calibrated), indent=2)
    if args.out:
        args.out.write_text(report + "\n", encoding="utf-8")
    print(report)
