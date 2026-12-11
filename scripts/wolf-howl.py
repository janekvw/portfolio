# Regenerates frontend/public/sounds/wolf-howl.wav: an 8-bit "cover" of a real
# gray wolf howl (Denali National Park, National Park Service, public domain:
# https://www.nps.gov/nps-audiovideo/legacy/mp3/nri/avElement/nri-WolfDENA.mp3).
# Usage, from a throwaway virtual environment:
#   python -m pip install miniaudio numpy
#   python scripts/wolf-howl.py nri-WolfDENA.mp3 frontend/public/sounds/wolf-howl.wav
# An 8-bit "cover" of a real howl: follow its pitch and loudness 60 times a second
# and play them, deeper, on a clean square-wave voice that moves from "a" to "oo". No recorded noise survives.
import sys, wave, miniaudio, numpy as np
src, out = sys.argv[1], sys.argv[2]
AR, SR, FPS = 22050, 11025, 60
# About ten semitones below the wolf: closer to the "awoooo" people imitate.
TRANSPOSE = 2 ** (-10 / 12)
d = miniaudio.decode_file(src, output_format=miniaudio.SampleFormat.FLOAT32, nchannels=1, sample_rate=AR)
x = np.frombuffer(d.samples, dtype=np.float32)[int(0.15*AR):int(2.85*AR)]
hop, win = AR // FPS, 1024
pitches, levels = [], []
for start in range(0, len(x) - win, hop):
    seg = x[start:start+win] - x[start:start+win].mean()
    ac = np.correlate(seg, seg, 'full')[win-1:]
    lo, hi = AR // 900, AR // 250
    lag = lo + int(np.argmax(ac[lo:hi]))
    clear = ac[lag] / (ac[0] + 1e-9) > 0.85
    pitches.append(AR / lag if clear else np.nan); levels.append(np.sqrt(np.mean(seg**2)))
pitches = np.array(pitches); levels = np.array(levels)
# Unclear frames (noise, breath) borrow the nearest clear pitch.
good = np.flatnonzero(~np.isnan(pitches))
pitches = np.array([pitches[good[np.argmin(np.abs(good - i))]] for i in range(len(pitches))])
# Smooth out tracking glitches (median of 5 frames).
pitches = np.array([np.median(pitches[max(0,i-2):i+3]) for i in range(len(pitches))])
levels = levels / levels.max()
# Fade out over the last 0.5 s, then 4-bit volume: 16 steps.
fade = int(0.5 * FPS); levels[-fade:] *= np.linspace(1, 0, fade) ** 1.5
levels = np.round(levels * 15) / 15
pitches = pitches * TRANSPOSE
# The vowel: "a" is bright (many harmonics), "oooo" is dark and round (few). A
# brightness limit slides from 1600 Hz to 550 Hz over the first 0.45 s.
frames = np.arange(len(pitches)) / FPS
brightness = 550 + 1050 * np.clip(1 - frames / 0.45, 0, 1)
duty, n_per_frame = 0.5, SR // FPS  # square wave
phase, samples = 0.0, []
for f0, amp, cutoff in zip(pitches, levels, brightness):
    t = np.arange(n_per_frame)
    ph = phase + 2*np.pi*f0*t/SR
    k_max = int((SR/2 - 200) // f0)
    wave_ = sum(np.sin(np.pi*k*duty)/k / (1 + (k*f0/cutoff)**4) * np.sin(k*ph + np.pi*k*duty)
                for k in range(1, k_max+1))
    samples.append(amp * wave_)
    phase = (ph[-1] + 2*np.pi*f0/SR) % (2*np.pi)
y = np.concatenate(samples); y /= np.max(np.abs(y))
y[:int(0.01*SR)] *= np.linspace(0, 1, int(0.01*SR))
pcm = np.clip(np.round(y * 120 + 128), 0, 255).astype(np.uint8)
with wave.open(out, 'wb') as w:
    w.setnchannels(1); w.setsampwidth(1); w.setframerate(SR); w.writeframes(pcm.tobytes())
print('seconds', round(len(y)/SR, 2), 'bytes', len(pcm))
print('pitch every 0.25 s:', [int(p) for p in pitches[::15]])
