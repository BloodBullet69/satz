#!/bin/bash
# run.sh <label> <ime-component> [from] [to] [chunk]
# Types gbv1 into the given keyboard on the emulator in chunks and pulls the raw records to results/raw/<label>-*.jsonl.
# Needs: emulator on $SERIAL (default emulator-5580), harness installed (harness/build.ps1), adb in $ADB.
set -e
export MSYS_NO_PATHCONV=1
HERE="$(cd "$(dirname "$0")" && (pwd -W 2>/dev/null || pwd))"
SERIAL=${SERIAL:-emulator-5580}; A="$ADB -s $SERIAL"
label=$1; ime=$2; from=${3:-0}; to=${4:-1274}; chunk=${5:-160}
mkdir -p "$HERE/results/raw"
$A push "$HERE/gbv1.jsonl" /data/local/tmp/gbc/gbv1.jsonl >/dev/null
$A shell ime set "$ime" >/dev/null
for ((s=from; s<to; s+=chunk)); do
  e=$((s+chunk<to ? s+chunk : to)); name="$label-$(printf %04d $s).jsonl"
  $A shell rm -f /sdcard/Android/data/ink.satz.compare/files/$name
  $A shell am instrument -w -e set /data/local/tmp/gbc/gbv1.jsonl -e out $name -e from $s -e to $e ink.satz.compare/.Runner | grep INSTRUMENTATION_RESULT
  $A pull /sdcard/Android/data/ink.satz.compare/files/$name "$HERE/results/raw/$name" >/dev/null
  echo "$label $s-$e $(($(wc -l < "$HERE/results/raw/$name")-1)) records"
done
