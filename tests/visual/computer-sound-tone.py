"""Plays the quiet tones computer-sound.txt asks for, from a program of its own (so not Minecraft's).

computer-sound-tone.py <client.log>: waits for "computersound: tone" lines and plays 3.5 s of a chord at each, quietly
(peaks at -26 dB), made here in memory. Ends at "computer-sound: done" or after ten minutes. Windows only.
"""
import io
import math
import os
import random
import struct
import sys
import time
import wave
import winsound

RATE = 44100
LEVEL = 0.05
SECONDS = 3.5


def chord():
    """One note per bar from bar 2 to 80, weaker towards the top, some stronger than others."""
    dice = random.Random(5)
    notes = [(bar * RATE / 1024, dice.uniform(0.2, 1) / bar ** 0.5, dice.uniform(0, 2 * math.pi)) for bar in range(2, 81)]
    # the notes repeat every 1024 frames, so one round is enough
    once = [sum(a * math.sin(2 * math.pi * hz * i / RATE + p) for hz, a, p in notes) for i in range(1024)]
    top = max(abs(s) for s in once)
    return [s / top for s in once]


def tone():
    data = io.BytesIO()
    with wave.open(data, "wb") as out:
        out.setnchannels(2)
        out.setsampwidth(2)
        out.setframerate(RATE)
        frames = bytearray()
        once = chord()
        for i in range(int(RATE * SECONDS)):
            frames += struct.pack("<hh", *([int(32767 * LEVEL * once[i % 1024])] * 2))
        out.writeframes(bytes(frames))
    return data.getvalue()


sound = tone()
log, played, end = sys.argv[1], 0, time.time() + 600
while time.time() < end:
    text = open(log, encoding="utf-8", errors="replace").read() if os.path.exists(log) else ""
    if "computer-sound: done" in text:
        break
    marks = text.count("computersound: tone")
    if marks > played:
        played = marks
        winsound.PlaySound(sound, winsound.SND_MEMORY)
    time.sleep(0.05)
print(f"tones played: {played}")
