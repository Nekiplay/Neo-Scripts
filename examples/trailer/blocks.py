import io
import json
import math
import os
import random
import zipfile
from functools import lru_cache

import numpy as np
from PIL import Image

client = zipfile.ZipFile(os.environ["TRAILER_CLIENT"])


@lru_cache(None)
def provided(name):
    prefix = "gui/sprites/" if name.startswith("hud/") else ""
    path = "assets/minecraft/textures/" + prefix + name
    im = Image.open(io.BytesIO(client.read(path))).convert("RGBA")
    # Анимированные текстуры хранят кадры друг под другом. HUD бывает прямоугольным.
    return im if prefix else im.crop((0, 0, im.width, im.width))


names = "stone dirt grass_block_top grass_block_side oak_log oak_log_top oak_leaves oak_planks stone_bricks cobblestone diamond_ore deepslate spruce_planks cherry_leaves mossy_stone_bricks gravel sand coal_ore glowstone torch".split()


def tile(name):
    im = provided("block/" + name + ".png")
    if im:
        a = np.array(im)
        if (
            name in ["grass_block_top", "oak_leaves"]
            and np.mean(np.abs(a[:, :, 1].astype(float) - a[:, :, 0])) < 10
        ):
            a[:, :, :3] = a[:, :, :3] * np.array([0.56, 0.88, 0.36])
        if name == "grass_block_side":
            overlay = provided("block/grass_block_side_overlay.png")
            if overlay:
                b = np.array(overlay)
                b[:, :, :3] = b[:, :, :3] * [0.56, 0.88, 0.36]
                return Image.alpha_composite(im, Image.fromarray(b))
        return Image.fromarray(a)
    raise ValueError(f"Missing block texture: {name}")


def atlas():
    ts = [tile(name) for name in names]
    w = min(256, max(x.width for x in ts))
    im = Image.new("RGBA", (w * len(ts), w))
    for j, x in enumerate(ts):
        im.paste(x.resize((w, w), Image.Resampling.NEAREST), (w * j, 0))
    return im.transpose(Image.Transpose.FLIP_TOP_BOTTOM)


def landscape(kind):
    R = random.Random(67)
    B = {}
    lights = []

    def put(x, y, z, m):
        B[x, y, z] = m

    def tree(x, y, z, m, h):
        for j in range(h):
            put(x, y + j, z, 4)
        for j in range(-2, 2):
            r = 2 if j < 0 else 1
            for i in range(-r, r + 1):
                for k in range(-r, r + 1):
                    if abs(k) == abs(i) == r and (R.random() < 0.54 or j == 1):
                        continue
                    if i or k or j > 0:
                        put(x + i, y + h + j, z + k, m)

    if kind == "mine":
        for x in range(-10, 11):
            for z in range(-9, 11):
                h = round(
                    max(0, (abs(x) - 4) * 1.3, (-z - 3) * 2) + R.random() * 1.28 - 0.68
                )
                if abs(x) <= 3 and z >= -1:
                    h = 0
                for y in range(-1, h + 1):
                    put(
                        x,
                        y,
                        z,
                        R.choice([0, 0, 0, 11, 15, 0, 0])
                        if y <= 0
                        else R.choice([0, 0, 0, 11, 0, 17]),
                    )
                for y in range(6 + R.randrange(3), 9):
                    put(x, y, z, 0)
        for x in range(-3, 4):
            for z in range(-4, -1):
                for y in range(1, max(2, -z) + 1):
                    put(x, y, z, R.choice([0, 11, 0]))
        for x, y, z in [
            (0, 1, 0),
            (-1, 1, 0),
            (0, 2, 0),
            (1, 1, -1),
            (-1, 2, -1),
            (0, 1, 1),
        ]:
            put(x, y, z, 10)
        for x, z in [(-3, 1), (3, 0), (-3, -2), (3, 4)]:
            lights.append((x + 0.5, 1.58, z + 0.5, 1.15))
        for x in [-4, 4]:
            for y in range(1, 6):
                put(x, y, -3, 4)
        for x in range(-4, 5):
            put(x, 5, -3, 7)
    else:
        for x in range(-27, 28):
            for z in range(-31, 20):
                h = round(
                    1
                    + (abs(x) - 10) * 0.45
                    + 1.4 * math.sin(0.46 * x + 0.3 * z)
                    + 1.4 * math.sin(z * 0.58)
                    - min(z + 15, 0) * 0.46
                )
                if abs(x) < 6 and z > -10:
                    h = 0
                if kind == "gate" and abs(x) < 4:
                    h = 0
                if h <= 0:
                    continue
                for y in range(max(0, h - 4), h + 1):
                    put(x, y, z, 2 if h == y else 1 if y >= h - 2 else 0)
                if R.random() < 0.048 and abs(x) > 5 and h >= 2:
                    tree(
                        x, h + 1, z, 13 if R.random() < 0.22 else 6, R.choice([4, 5, 6])
                    )
        if kind in ("altar", "floor"):
            for x in range(-3, 4):
                for z in range(-3, 4):
                    if abs(x) + abs(z) > 5:
                        continue
                    put(x, 0, z, 9)
                    put(x, 1, z, R.choice([8, 14, 8, 8]))
            if kind == "altar":
                put(0, 2, 0, 8)
            for x in [-2, 2]:
                for z in [-2, 2]:
                    lights.append((x + 0.5, 2.58, z + 0.5, 1))
            for x, z in [(-6, -4), (6, -3), (-7, 1), (7, 4)]:
                for i in range(-2, 3):
                    for j in range(-2, 3):
                        put(x + i, 1, z + j, 2)
                tree(x, 2, z, 13 if z < 0 else 6, 5)
        if kind in ("gate", "lake"):
            for z in range(-30, 20 if kind == "gate" else 1):
                for x in range(-2, 3):
                    put(x, 1, z, 7 if abs(x) < 2 else 12)
                    if abs(x) == 2 and z % 4 == 0:
                        put(x, 2, z, 4)
                        lights.append((x + 0.5, 3.58, z + 0.5, 1))
            for z in [2, -6, -14, -22] if kind == "gate" else [-6, -14, -22]:
                for x in [-3, 3]:
                    for y in range(1, 7):
                        put(x, y, z, 4 if y > 2 else 8)
                for x in range(-4, 5):
                    put(x, 7, z, 12)
                    put(x, 6, z, 7 if abs(x) != 2 else 18)
                for x in [-5, 5]:
                    put(x, 8, z, 12)
            for i in [-1, 1]:
                for z in range(-24, 17, 6):
                    for j in range(-2, 3):
                        for k in range(-2, 3):
                            put(6 * i + j, 1, z + k, 2)
                    tree(6 * i, 2, z, R.choice([13, 6]), 5)
    return B, lights


def model(name):
    return json.loads(client.read("assets/minecraft/models/" + name + ".json"))


def surfaces(kind):
    # Выводим только открытые грани и рассчитываем затенение вершин по соседним блокам.
    B, lamps = landscape(kind)
    torch = model(model("block/torch")["parent"].split(":")[-1])["elements"][0]
    for x, y, z, _ in lamps:
        B[math.floor(x), math.floor(y), math.floor(z)] = 19
    directions = [(1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)]
    quads = []
    for (x, y, z), i in B.items():
        for dx, dy, dz in directions:
            if y + dy < 0 or (dx == 0 and dz == 0 and y == 0 and dy < 0):
                continue
            if (x + dx, y + dy, z + dz) in B and B[x + dx, y + dy, z + dz] not in [
                19,
                6,
                13,
            ]:
                continue
            k = (
                (2 if dy > 0 else 1 if dy < 0 else 3)
                if i == 2
                else (5 if i == 4 and dy else i)
            )
            q = []
            for a, b in [(0, 0), (0, 1), (1, 1), (1, 0)]:
                u, v, h = (
                    (a, b, (dz + 1) // 2)
                    if dz
                    else ((dx + 1) // 2, b, a)
                    if dx
                    else (a, (dy + 1) // 2, b)
                )
                ao = 1.0
                if i == 19:
                    u, v, h = [
                        (l + (r - l) * t) / 16
                        for l, r, t in zip(torch["from"], torch["to"], [u, v, h])
                    ]
                    a, b = (7 + 2 * a) / 16, (8 + 2 * b) / 16 if dy else 10 * b / 16
                else:
                    sx, sy, sz = 2 * u - 1, 2 * v - 1, 2 * h - 1
                    for ex, ey, ez in (
                        [(dx, sy, 0), (dx, 0, sz)]
                        if dx
                        else [(sx, dy, 0), (0, dy, sz)]
                        if dy
                        else [(sx, 0, dz), (0, sy, dz)]
                    ):
                        if (x + ex, y + ey, z + ez) in B and B[
                            x + ex, y + ey, z + ez
                        ] != 19:
                            ao -= 0.155
                q.append([x + u, y + v, z + h, dx, dy, dz, a, b, ao, k])
            quads.append(q)
    data = np.array(quads, "f")
    pos = data[:, :, :3]
    normal = data[:, :, 3:6]
    c = data[:, :, 8:9] * (
        0.78
        + 0.22 * normal[:, :, 1:2]
        - 0.12 * normal[:, :, 0:1]
        + 0.05 * normal[:, :, 2:3]
    )
    rgb = c * (
        np.float32([0.51, 0.56, 0.73])
        if kind == "mine"
        else np.float32([0.52, 0.63, 0.87])
        if kind == "lake"
        else np.float32([0.96, 0.94, 0.87])
    )
    for x, y, z, s in lamps:
        idx = np.where(np.sum((pos[:, 0, :] - [x, y, z]) ** 2, axis=1) < 49)[0]
        L = [x, y, z] - pos[idx]
        ds = (L**2).sum(2, keepdims=True)
        bright = (
            (
                0.56
                + np.maximum(0, (L * normal[idx]).sum(2, keepdims=True))
                / np.sqrt(ds + 0.1)
            )
            * 1.35
            / (ds + 1)
        )
        rgb[idx] += c[idx] * bright * [1, 0.58, 0.21]
    return np.concatenate([pos, data[:, :, 6:8], rgb, data[:, :, 9:]], axis=2)[
        :, [0, 1, 2, 0, 2, 3], :
    ].astype("f"), lamps
