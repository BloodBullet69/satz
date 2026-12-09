#!/bin/bash
# run-swipe.sh <label> <ime-component> <set.jsonl> [from] [to] [chunk]
# Swipes a set of recorded traces (app/swipe/tools/gbswipe.py) into the given keyboard on the emulator in chunks and
# pulls the raw records to results/raw-swipe/<label>-*.jsonl. The set and the raw records stay local.
# Needs: emulator on $SERIAL (default emulator-5580), harness installed (harness/build.ps1), adb in $ADB.
set -e
export MSYS_NO_PATHCONV=1
HERE="$(cd "$(dirname "$0")" && (pwd -W 2>/dev/null || pwd))"
SERIAL=${SERIAL:-emulator-5580}; A="$ADB -s $SERIAL"
label=$1; ime=$2; set=$3; from=${4:-0}; to=${5:-$(wc -l < "$set")}; chunk=${6:-100}
mkdir -p "$HERE/results/raw-swipe"
$A shell mkdir -p /data/local/tmp/gbc
$A push "$set" /data/local/tmp/gbc/swipe-set.jsonl >/dev/null
$A shell ime set "$ime" >/dev/null
for ((s=from; s<to; s+=chunk)); do
  e=$((s+chunk<to ? s+chunk : to)); name="$label-$(printf %04d $s).jsonl"
  $A shell rm -f /sdcard/Android/data/ink.satz.compare/files/$name
  $A shell am instrument -w -e set /data/local/tmp/gbc/swipe-set.jsonl -e out $name -e from $s -e to $e ink.satz.compare/.SwipeRunner | grep INSTRUMENTATION_RESULT
  $A pull /sdcard/Android/data/ink.satz.compare/files/$name "$HERE/results/raw-swipe/$name" >/dev/null
  echo "$label $s-$e $(($(wc -l < "$HERE/results/raw-swipe/$name")-1)) records"
done
