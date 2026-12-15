"""PinLog 배경음악을 직접 합성한다 (표준 라이브러리만 사용).

외부 음원을 쓰지 않고 사각파·삼각파·노이즈로 만든 칩튠이라 저작권 문제가 없다.
곡마다 마디 수가 딱 떨어지게 만들어서, 영상이 곡보다 길면 처음부터 반복해도 이어진다(곡 안에 페이드 없음).
영상 끝 페이드아웃은 합성할 때 FFmpeg 가 건다.

사용:
    python generate_bgm.py <출력 폴더>
    → sunny.wav, chill.wav, adventure.wav 를 만든다. mp3 로 바꿔 static/bgm/ 에 넣는다:
    ffmpeg -i sunny.wav -ac 2 -b:a 128k sunny.mp3
"""
import math
import random
import struct
import sys
import wave

SR = 44100
NOTE = {'C': 0, 'C#': 1, 'D': 2, 'D#': 3, 'E': 4, 'F': 5, 'F#': 6, 'G': 7, 'G#': 8, 'A': 9, 'A#': 10, 'B': 11}


def hz(name, octave):
    return 440.0 * 2 ** ((NOTE[name] + 12 * (octave + 1) - 69) / 12)


CHORD_SHAPES = {'': [0, 4, 7], 'm': [0, 3, 7], 'maj7': [0, 4, 7, 11], 'm7': [0, 3, 7, 10], '7': [0, 4, 7, 10]}


def chord(symbol, octave):
    root = symbol[:2] if len(symbol) > 1 and symbol[1] == '#' else symbol[:1]
    shape = CHORD_SHAPES[symbol[len(root):]]
    base = NOTE[root] + 12 * (octave + 1)
    return [440.0 * 2 ** ((base + i - 69) / 12) for i in shape]


class Mix:
    def __init__(self, seconds, seed):
        self.buf = [0.0] * int(seconds * SR)
        self.rand = random.Random(seed)

    def add(self, start, dur, fn, vol, attack=0.004, release=0.05):
        s0 = int(start * SR)
        n = int(dur * SR)
        size = len(self.buf)
        for i in range(n):
            # 곡 끝을 넘는 소리는 처음으로 감아 넣는다 → 반복 재생해도 꼬리가 끊기지 않는다
            idx = (s0 + i) % size
            t = i / SR
            e = min(1.0, t / attack) if attack > 0 else 1.0
            if t > dur - release:
                e *= max(0.0, (dur - t) / release)
            self.buf[idx] += fn(t) * vol * e

    def square(self, start, dur, f, vol, duty=0.25, release=0.05):
        self.add(start, dur, lambda t: 1.0 if (f * t) % 1 < duty else -1.0, vol, release=release)

    def tri(self, start, dur, f, vol, attack=0.004, release=0.05):
        self.add(start, dur, lambda t: (lambda p: 4 * p - 1 if p < 0.5 else 3 - 4 * p)((f * t) % 1), vol,
                 attack=attack, release=release)

    def kick(self, start, vol=0.8):
        self.add(start, 0.2, lambda t: math.sin(2 * math.pi * (130 * t - 240 * t * t)) * math.exp(-t * 14), vol,
                 attack=0.001, release=0.02)

    def snare(self, start, vol=0.25):
        r = self.rand
        self.add(start, 0.14, lambda t: r.uniform(-1, 1) * math.exp(-t * 24), vol, attack=0.001, release=0.02)

    def hat(self, start, vol=0.08):
        r = self.rand
        self.add(start, 0.04, lambda t: r.uniform(-1, 1) * math.exp(-t * 80), vol, attack=0.0005, release=0.01)

    def render(self, peak_target=0.7):
        peak = max(abs(x) for x in self.buf) or 1
        g = peak_target / peak
        return [max(-1.0, min(1.0, x * g)) for x in self.buf]


def write(path, samples):
    with wave.open(path, 'wb') as w:
        w.setnchannels(2)
        w.setsampwidth(2)
        w.setframerate(SR)
        data = bytearray()
        for x in samples:
            v = int(x * 32767)
            data += struct.pack('<hh', v, v)
        w.writeframes(bytes(data))


def sunny():
    """맑은 날 — 밝고 경쾌한 칩튠 (120bpm, 16마디 = 32초)"""
    bpm, bars = 120, 16
    beat = 60 / bpm
    bar = beat * 4
    m = Mix(bars * bar, seed=1)
    prog = ['C', 'G', 'Am', 'F'] * 4
    melody = [('E', 6), ('G', 6), ('A', 6), ('G', 6), ('D', 6), ('E', 6), ('C', 6), ('D', 6)]
    for b, sym in enumerate(prog):
        t0 = b * bar
        tones = chord(sym, 5)
        arp = [tones[0], tones[1], tones[2], tones[0] * 2]
        for k in range(8):
            m.square(t0 + k * beat / 2, beat / 2 * 0.9, arp[k % 4], 0.07)
        root = chord(sym, 2)[0]
        for k in range(4):
            m.tri(t0 + k * beat, beat * 0.9, root if k % 2 == 0 else root * 1.5, 0.3)
            m.kick(t0 + k * beat, 0.6 if k % 2 == 0 else 0.4)
            m.hat(t0 + k * beat + beat / 2)
            if k % 2 == 1:
                m.snare(t0 + k * beat, 0.18)
        # 4마디부터 멜로디
        if b >= 4:
            for k in range(2):
                nm, oc = melody[(b * 2 + k) % len(melody)]
                m.square(t0 + k * beat * 2, beat * 1.8, hz(nm, oc), 0.06, duty=0.5)
    return m.render()


def chill():
    """잔잔한 오후 — 느리고 부드러운 곡 (84bpm, 8마디 ≈ 22.9초)"""
    bpm, bars = 84, 8
    beat = 60 / bpm
    bar = beat * 4
    m = Mix(bars * bar, seed=2)
    prog = ['Cmaj7', 'Am7', 'Fmaj7', 'G7'] * 2
    for b, sym in enumerate(prog):
        t0 = b * bar
        # 부드러운 화음 (삼각파, 천천히 들어오고 길게 빠짐)
        for f in chord(sym, 4):
            m.tri(t0, bar * 0.98, f, 0.06, attack=0.25, release=0.4)
        root = chord(sym, 2)[0]
        m.tri(t0, beat * 1.8, root, 0.28, release=0.2)
        m.tri(t0 + beat * 2, beat * 1.8, root * 1.5, 0.22, release=0.2)
        # 가벼운 리듬
        for k in range(4):
            m.kick(t0 + k * beat, 0.35 if k in (0, 2) else 0.0)
            m.hat(t0 + k * beat + beat / 2, 0.05)
        # 느린 멜로디 (2박마다)
        tones = chord(sym, 5)
        for k, idx in enumerate([2, 1]):
            m.square(t0 + k * beat * 2 + beat * 0.5, beat * 1.4, tones[idx], 0.035, duty=0.5, release=0.3)
    return m.render(0.6)


def adventure():
    """설레는 출발 — 힘찬 행진풍 (132bpm, 16마디 ≈ 29.1초)"""
    bpm, bars = 132, 16
    beat = 60 / bpm
    bar = beat * 4
    m = Mix(bars * bar, seed=3)
    prog = ['C', 'F', 'G', 'C', 'Am', 'F', 'G', 'G'] * 2
    lead = [('C', 6), ('E', 6), ('G', 6), ('E', 6), ('F', 6), ('A', 6), ('G', 6), ('D', 6),
            ('E', 6), ('C', 6), ('A', 5), ('C', 6), ('B', 5), ('D', 6), ('G', 5), ('B', 5)]
    for b, sym in enumerate(prog):
        t0 = b * bar
        tones = chord(sym, 5)
        # 8분음 반주
        for k in range(8):
            m.square(t0 + k * beat / 2, beat / 2 * 0.6, tones[k % 3], 0.05)
        root = chord(sym, 2)[0]
        for k in range(8):
            m.tri(t0 + k * beat / 2, beat / 2 * 0.85, root if k % 2 == 0 else root * 2, 0.26)
        for k in range(4):
            m.kick(t0 + k * beat, 0.65)
            m.hat(t0 + k * beat + beat / 2, 0.07)
            if k % 2 == 1:
                m.snare(t0 + k * beat, 0.22)
        nm, oc = lead[b % len(lead)]
        m.square(t0, beat * 1.9, hz(nm, oc), 0.065, duty=0.5)
        nm2, oc2 = lead[(b + 3) % len(lead)]
        m.square(t0 + beat * 2, beat * 1.9, hz(nm2, oc2), 0.055, duty=0.5)
    return m.render()


if __name__ == '__main__':
    out = sys.argv[1] if len(sys.argv) > 1 else '.'
    for name, fn in (('sunny', sunny), ('chill', chill), ('adventure', adventure)):
        samples = fn()
        write(f'{out}/{name}.wav', samples)
        print(name, round(len(samples) / SR * 1000), 'ms')
