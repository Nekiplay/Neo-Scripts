"""Сборка трейлера на Linux. Клиентский JAR используется только как ZIP."""

import argparse
import contextlib
import hashlib
import json
import os
import shutil
import subprocess
import urllib.request
from pathlib import Path

SCENES = {
    "all": (0, 60),
    "sky": (0, 6),
    "orbit": (6, 14),
    "ore": (14, 21),
    "diamond": (21, 28),
    "floor": (28, 32),
    "hud": (32, 37),
    "fog": (37, 41),
    "model": (41, 46),
    "pizza": (46, 53),
    "fireworks": (53, 57),
    "end": (57, 60),
}


def fonts():
    families = {
        "oxanium": "Oxanium",
        "spacegrotesk": "SpaceGrotesk",
        "jetbrainsmono": "JetBrainsMono",
    }
    for family, checksum in json.loads(Path("fonts.json").read_text()).items():
        target = Path("build", family + ".ttf")
        if (
            target.exists()
            and hashlib.sha256(target.read_bytes()).hexdigest() == checksum
        ):
            continue
        url = f"https://raw.githubusercontent.com/google/fonts/main/ofl/{family}/{families[family]}%5Bwght%5D.ttf"
        with urllib.request.urlopen(url, timeout=45) as r:
            data = r.read()
        if hashlib.sha256(data).hexdigest() != checksum:
            raise ValueError(f"Проверьте версию шрифта {family} в fonts.json")
        target.write_bytes(data)


def run():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("client", type=Path, help="Путь к клиентскому JAR 26.4.1")
    p.add_argument("--scene", choices=SCENES, default="all")
    p.add_argument("--output", type=Path)
    p.add_argument(
        "--background",
        type=Path,
        help="Готовый фоновый видеоряд 60 с, 1280×720, 24 кадра/с",
    )
    p.add_argument(
        "--save-background",
        action="store_true",
        help="Сохранить фоновый видеоряд полного ролика в build/background.mp4",
    )
    args = p.parse_args()
    if args.save_background and (args.background or args.scene != "all"):
        p.error("Для сохранения фона нужен полный рендер без --background")
    output = (args.output or Path("Neo-Scripts-" + args.scene + ".mp4")).absolute()
    if output.suffix.lower() != ".mp4":
        p.error("Укажите выходной файл .mp4")
    if not shutil.which("ffmpeg"):
        p.error("Установите FFmpeg")
    os.environ["TRAILER_CLIENT"] = str(args.client.resolve(strict=True))
    background = args.background.resolve(strict=True) if args.background else None
    if background == output:
        p.error("Фон и результат должны быть разными файлами")
    os.chdir(Path(__file__).resolve().parent)
    Path("build").mkdir(exist_ok=True)
    fonts()
    from edit import compose
    from engine import H, Image, W, fps
    from voxel import frame

    a, b = SCENES[args.scene]
    raw = [
        "-f",
        "rawvideo",
        "-pix_fmt",
        "rgb24",
        "-s",
        f"{W}x{H}",
        "-r",
        str(fps),
        "-i",
        "-",
    ]
    ff = ["ffmpeg", "-nostdin", "-v", "error", "-y"]
    temp = output.with_suffix(".partial.mp4")
    with contextlib.ExitStack() as stack:
        if background:
            reader = stack.enter_context(
                subprocess.Popen(
                    ff
                    + [
                        "-ss",
                        str(a),
                        "-i",
                        str(background),
                        "-t",
                        str(b - a),
                        "-pix_fmt",
                        "rgb24",
                        "-f",
                        "rawvideo",
                        "-",
                    ],
                    stdout=subprocess.PIPE,
                )
            )
        if args.save_background:
            cache = stack.enter_context(
                subprocess.Popen(
                    ff
                    + raw
                    + [
                        "-c:v",
                        "libx264",
                        "-preset",
                        "ultrafast",
                        "-crf",
                        "10",
                        "-pix_fmt",
                        "yuv444p",
                        "build/background.mp4",
                    ],
                    stdin=subprocess.PIPE,
                )
            )
        enc = stack.enter_context(
            subprocess.Popen(
                ff
                + raw
                + [
                    "-ss",
                    str(a),
                    "-i",
                    "music.m4a",
                    "-t",
                    str(b - a),
                    "-c:v",
                    "libx264",
                    "-threads",
                    "2",
                    "-preset",
                    "veryfast",
                    "-crf",
                    "17",
                    "-pix_fmt",
                    "yuv420p",
                    "-c:a",
                    "aac",
                    "-b:a",
                    "224k",
                    "-movflags",
                    "+faststart",
                    str(temp),
                ],
                stdin=subprocess.PIPE,
            )
        )
        for i in range(a * fps, b * fps):
            if i % fps == 0:
                print(f"{i // fps - a} / {b - a} s", flush=True)
            t = i / fps
            im = (
                Image.frombytes("RGB", (W, H), reader.stdout.read(W * H * 3))
                if background
                else frame(t)
            )
            if args.save_background:
                cache.stdin.write(im.tobytes())
            enc.stdin.write(compose(im, t).tobytes())
        enc.stdin.close()
        if args.save_background:
            cache.stdin.close()
    if (
        enc.returncode
        or (background and reader.returncode)
        or (args.save_background and cache.returncode)
    ):
        raise RuntimeError("Сбой FFmpeg")
    temp.replace(output)
    print(output)


if __name__ == "__main__":
    run()
