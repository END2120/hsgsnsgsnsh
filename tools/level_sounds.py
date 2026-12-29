"""Brings the match sounds to one perceived loudness and writes them as ogg.

Loudness = K-weighted level (as in ITU-R BS.1770) of the loudest 200 ms, which compares short ticks and longer
jingles fairly. Gain to the target, then a look-ahead limiter keeps peaks below the ceiling.

usage: python3 tools/level_sounds.py <src.json: {name: source file}> <output folder>
"""
import json, subprocess, sys
import numpy as np

SR = 48000
TARGET = -14.0      # LUFS of the loudest 200 ms
CEILING = -1.0      # dBFS


def decode(path):
    raw = subprocess.run(['ffmpeg', '-v', 'error', '-i', path, '-f', 'f32le', '-ac', '2', '-ar', str(SR), '-'],
                         capture_output=True, check=True).stdout
    return np.frombuffer(raw, np.float32).reshape(-1, 2).astype(np.float64)


def kweight(x):
    n = len(x)
    f = np.fft.rfftfreq(n, 1 / SR)
    r = f / 38.1
    hp = r ** 2 / np.sqrt((1 - r ** 2) ** 2 + (2 * r) ** 2 + 1e-12)
    shelf = 10 ** ((4 / 20) * (1 / (1 + (1500 / np.maximum(f, 1)) ** 2)))
    return np.stack([np.fft.irfft(np.fft.rfft(x[:, c]) * hp * shelf, n) for c in range(2)], 1)


def loudness(x, window=0.2):
    w = int(window * SR)
    e = (kweight(np.concatenate([x, np.zeros((w, 2))])) ** 2).sum(1)
    c = np.concatenate([[0], np.cumsum(e)])
    return -0.691 + 10 * np.log10(((c[w:] - c[:-w]) / w).max() + 1e-12)


def limit(x, ceiling_db, look=0.003, release=0.06):
    ceil = 10 ** (ceiling_db / 20)
    peak = np.abs(x).max(1)
    need = np.minimum(1.0, ceil / np.maximum(peak, 1e-9))
    if need.min() >= 1:
        return x
    n = int(look * SR)
    # gain must already be down "look" seconds before the peak
    pad = np.concatenate([need, np.ones(n)])
    g = np.min(np.lib.stride_tricks.sliding_window_view(pad, n + 1), axis=1)
    out = np.empty_like(g)
    cur, k = 1.0, np.exp(-1 / (release * SR))
    for i, v in enumerate(g):
        cur = v if v < cur else 1 - (1 - cur) * k if 1 - (1 - cur) * k < v else v
        out[i] = cur
    s = np.convolve(np.concatenate([np.ones(n), out]), np.ones(n) / n, 'full')[n:n + len(out)]
    y = x * np.minimum(s, 1)[:, None]
    return np.clip(y, -ceil, ceil)


if __name__ == '__main__':
    src = json.load(open(sys.argv[1]))
    for name, path in sorted(src.items()):
        x = decode(path)
        before = loudness(x)
        y = x
        for _ in range(4):  # the limiter takes a little loudness away again
            y = limit(y * 10 ** ((TARGET - loudness(y)) / 20), CEILING)
        out = '%s/%s.ogg' % (sys.argv[2], name)
        subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 'f32le', '-ac', '2', '-ar', str(SR), '-i', '-',
                        '-c:a', 'libvorbis', '-q:a', '7', out], input=y.astype(np.float32).tobytes(), check=True)
        z = decode(out)
        print('%-16s %6.1f -> %6.1f LUFS (200 ms max), peak %5.1f -> %5.1f dBFS, %.2f s' % (
            name, before, loudness(z), 20 * np.log10(np.abs(x).max()), 20 * np.log10(np.abs(z).max()), len(z) / SR))
