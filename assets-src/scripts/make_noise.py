"""
合成 4 种可无缝循环的底噪，输出 90 秒单声道 OGG（Opus 40kbps）

为什么用频域合成
----------------
直接按样本生成噪声再首尾相接，循环点会有明显的"咔"声（波形不连续）。
这里在频域按功率谱生成、随机相位后做逆变换，得到的是以 90 秒为周期的信号，
首尾天然连续，循环播放听不到接缝。

用法
----
    python make_noise.py --out ..\\..\\app\\src\\main\\assets\\noise

需要 numpy 与 ffmpeg（ffmpeg 用于压成 ogg，找不到时会保留 wav）。
"""

import argparse
import os
import shutil
import subprocess
import sys
import wave

import numpy as np

SR = 24000
SECONDS = 90
LUFS = -18.0


def spectrum_noise(n, shape):
    """按 shape(freq) 生成周期噪声，长度 n，返回 [-1, 1] 的单声道信号"""
    freqs = np.fft.rfftfreq(n, d=1.0 / SR)
    freqs[0] = freqs[1] if len(freqs) > 1 else 1.0
    mag = shape(freqs)
    phase = np.random.default_rng(20261211).uniform(0, 2 * np.pi, len(freqs))
    spec = mag * np.exp(1j * phase)
    sig = np.fft.irfft(spec, n=n)
    sig = sig / (np.max(np.abs(sig)) + 1e-12)
    return sig


def shape_white(f):
    return np.ones_like(f)


def shape_pink(f):
    return 1.0 / np.sqrt(f)


def shape_brown(f):
    return 1.0 / f


def shape_fan(f):
    # 棕噪底盘 + 200Hz 附近的一点共振 + 极缓慢起伏，接近风扇的"呼呼"感
    base = 1.0 / (f ** 1.35)
    hump = 0.6 * np.exp(-0.5 * ((np.log(f / 200.0)) / 0.5) ** 2)
    return base + hump


SHAPES = {
    "white": shape_white,
    "pink": shape_pink,
    "brown": shape_brown,
    "fan": shape_fan,
}


def write_wav(path, sig):
    pcm = np.clip(sig, -1.0, 1.0)
    pcm = (pcm * 32767.0).astype("<i2")
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(pcm.tobytes())


def encode(path_wav, path_ogg):
    ffmpeg = shutil.which("ffmpeg")
    if not ffmpeg:
        print(f"  ! 未找到 ffmpeg，保留 {os.path.basename(path_wav)}")
        return False
    cmd = [
        ffmpeg, "-y", "-v", "error",
        "-i", path_wav,
        "-af", f"loudnorm=I={LUFS}:TP=-2:LRA=7",
        "-ac", "1", "-c:a", "libopus", "-b:a", "40k",
        path_ogg,
    ]
    subprocess.run(cmd, check=True)
    os.remove(path_wav)
    return True


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default=os.path.join("..", "..", "app", "src", "main", "assets", "noise"))
    ap.add_argument("--seconds", type=int, default=SECONDS)
    args = ap.parse_args()

    os.makedirs(args.out, exist_ok=True)
    n = int(args.seconds * SR)
    for name, shape in SHAPES.items():
        sig = spectrum_noise(n, shape)
        # 风扇加一点 0.02Hz 的缓慢起伏，避免长时间听感发死
        if name == "fan":
            t = np.arange(n) / SR
            sig = sig * (1.0 + 0.12 * np.sin(2 * np.pi * 0.02 * t))
        wav = os.path.join(args.out, f"{name}.wav")
        ogg = os.path.join(args.out, f"{name}.ogg")
        write_wav(wav, sig)
        ok = encode(wav, ogg)
        size = os.path.getsize(ogg if ok else wav) / 1024
        print(f"  {name:6s} -> {os.path.basename(ogg if ok else wav):12s} {size:7.1f} KB")
    print("完成")


if __name__ == "__main__":
    sys.exit(main())
