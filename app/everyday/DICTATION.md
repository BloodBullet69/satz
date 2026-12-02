# Historical dictation concept and model probe

This document preserves the original pre-integration proposal and its experiment. For the shipping interaction and open work, see the [changelog](../../CHANGELOG.md). The keyboard stays visible during dictation. Stop starts local transcription and automatic insertion; the earlier transcript-review proposal has been retired.

The [supplied visual reference](dictation-reference.jpg) is the primary interaction reference. It shows a short horizontal strip, a wide dotted amplitude display, a round cancel control and a separate round confirm control. The crop establishes relative placement within the strip. Its location on a full screen and behavior during recognition are unspecified.

For Satz, reuse the keyboard's toolbar area and space below it as needed. Retain the current editor connection and selection, keep the keys accessible when idle, announce recording and processing states for accessibility, and provide cancel and confirm as separately labeled actions. Cancel should discard the recording and draft. Confirm should finish local recognition and commit the reviewed transcript once. Use live audio amplitude for the meter. Define interrupted-recording behavior and editor-switch cancellation before adding microphone access.

Investigate the German/English-capable NVIDIA Parakeet variant first in a separate milestone. Compare offline word error rate, punctuation, mixed speech, technical names, sustained RAM, heat and elapsed time on the reference phone. Include short clips and longer recordings with the user's 30–60 second processing allowance. Verify exact model and runtime licenses. Keep audio and transcripts local. The current keyboard remains independent of model and microphone initialization.

The first candidate to benchmark is Parakeet TDT 0.6B v3. NVIDIA lists multilingual recognition and CC BY 4.0 for the weights. Check the precise model revision and deployment dependencies when starting the phone trial. [NVIDIA model card](https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3)

## First Android replay

The x86_64 Android emulator transcribed two public samples using Parakeet TDT 0.6B v3 INT8 and two CPU threads. Initializing the recognizer took 6.428 seconds. Decoding 6.597 seconds of audio took another 1.483 seconds. The German output was “Alles hat ein Ende, nur die Wurst hat zwei.” The English output was “Ask not what your country can do for you, ask what you can do for your country.” Both samples came from the export's test folder. This is a compatibility check with file input. Mixed-language speech, microphone capture, committing text, sustained memory and handset performance still need measurement. [Android output](results/0.4.6/parakeet-android.txt)

To reproduce, place the three INT8 ONNX files, tokens.txt and test_wavs/de.wav and en.wav at the root of a local cache, retaining their filenames. The script checks the exact file hashes. [Pinned model export](https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/tree/ed5d745623472f97cfc2e6c2916ee248798fc5a8)

Extract sherpa-onnx-v2.0.3-android-x86_64-termux-shared.tar.bz2 into that cache (SHA-256 505743a1fc97204193a54a53d0ebbc76325a79f7091a7cd1901ac77a655c728a). Extract only ./data/data/com.termux/files/usr/lib/libc++_shared.so from the data archive in the x86_64 Termux libc++ version 30 package into its original relative path. Its deb package SHA-256 is c9bcd9a8067a19c9c0e4893a72d314a2e37d6b67ce8dd05c67b9bbacad044b4f. NDK 27's library lacks a symbol required by this CLI. [Runtime release](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v2.0.3) · [Termux package](https://packages.termux.dev/apt/termux-main/pool/main/libc/libc++/libc++_30_x86_64.deb)

From the repository on this workstation run:

~~~powershell
./app/everyday/PROBE-VOICE.ps1 -Cache ../../work/046/voice -Adb ../../work/phase2/sdk/platform-tools/adb.exe
~~~

For app integration, isolate speech-model loading from keyboard startup, measure peak memory on arm64, then test locally captured audio and cancellation during editor switches. The idle toolbar should keep the mic visible. During capture the dotted amplitude display should react to actual microphone input, with separate cancel and confirm controls.
