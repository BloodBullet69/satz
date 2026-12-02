"""Convert the two public Parakeet test WAV files to the microphone IPC format."""
import hashlib
from pathlib import Path
import sys
import wave
import numpy as np
from scipy.signal import resample_poly
from math import gcd

source, output = map(Path, sys.argv[1:])
for lang, sha in (("de","36d3c4845b9808a1656a2a2e92d884590e2db94389e6fe559643291ae0cd3710"),
                  ("en","148b936b43ce7c546a866e64da059f0458aee2d65e617f16e9d94f06e8d99ed6")):
    path = source / (lang+".wav")
    if hashlib.sha256(path.read_bytes()).hexdigest() != sha:
        raise ValueError("Unexpected public audio")
    with wave.open(str(path)) as clip:
        assert clip.getsampwidth() == 2 and clip.getnchannels() == 1
        rate = clip.getframerate()
        samples = np.frombuffer(clip.readframes(clip.getnframes()),dtype="<i2").astype(float)
    factor = gcd(16000,rate)
    pcm = resample_poly(samples,16000//factor,rate//factor)
    np.clip(np.rint(pcm),-32768,32767).astype("<i2").tofile(output / ("voice-"+lang+".pcm"))
