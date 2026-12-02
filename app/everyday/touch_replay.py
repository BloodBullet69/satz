"""Evaluate same-row border decisions on later tasks of each public TSI writer."""
from collections import Counter, defaultdict
from pathlib import Path
import csv
import json
import math
import sys

cache = Path(sys.argv[1])
keys = json.loads((cache / "keyboard_data.json").read_text())["keys_info"]
width = 135
rows = ("qwertyuiop", "asdfghjkl", "zxcvbnm")
offsets = defaultdict(list)
stats = defaultdict(Counter)
eligible = Counter()

with (cache / "touch_data.csv").open(newline="", encoding="utf-8") as file:
    for tap in csv.DictReader(file):
        target = tap["ref_char"]
        if not any(target in row for row in rows):
            continue
        x = float(tap["first_frame_touch_x"])
        y = float(tap["first_frame_touch_y"])
        owner = tap["participant_id"]
        key = keys[target]
        shift = (x - key["key_center_x"]) / width
        if tap["task_id"] in ("task1","task2"):
            if abs(shift) <= .75 and abs(y-key["key_center_y"]) < key["key_height"]*.5:
                offsets[owner,target].append(shift)
            continue
        physical = next((name for name,k in keys.items() if abs(x-k["key_center_x"]) <= k["key_width"]*.5
                         and abs(y-k["key_center_y"]) <= k["key_height"]*.5), None)
        layout = next((row for row in rows if physical and physical in row), "")
        answers = dict.fromkeys(("static","personal","context","combined"),physical)
        if layout:
            dx = (x-keys[physical]["key_center_x"]) / width
            index = layout.index(physical) + (1 if dx>0 else -1)
            if abs(dx)>=.36 and 0<=index<len(layout):
                eligible["border"] += 1
                neighbor = layout[index]
                values = tap["lm_scores"]
                lm = None if values=="nan" else json.loads(values)
                def score(k, use_offset, use_context):
                    samples = offsets[owner,k]
                    bias = max(-.18,min(.18,sum(samples)/(len(samples)+32))) if use_offset else 0
                    distance = (x-keys[k]["key_center_x"])/width-bias
                    weight = math.log(max(.001,lm[ord(k)-97])) if use_context and lm else 0
                    return -distance**2 + .035*max(-5,weight)
                for mode in ("personal","context","combined"):
                    args = mode!="context",mode!="personal"
                    if score(neighbor,*args)>score(physical,*args):
                        answers[mode]=neighbor
        eligible["evaluated"] += 1
        for mode, answer in answers.items():
            group = stats[mode]
            group["correct"] += answer==target
            group["rescued"] += physical!=target and answer==target
            group["spoiled"] += physical==target and answer!=target

print(json.dumps({"held_tasks":["task3","task4"],"counts":eligible,"methods":stats},indent=2))
