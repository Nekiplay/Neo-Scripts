import math
import re
from functools import lru_cache

from PIL import Image, ImageDraw

from engine import H, W, ease
from feature import feature, fireworks, pizza_hud
from items import center, hologram, hud
from orbit import font, orbit


def fadeinout(t, a, b, d=0.31):
    return min(ease((t - a) / d), ease((b - t) / d))


def paste(im, overlay, x, y, alpha):
    im.paste(
        overlay,
        (int(x), int(y)),
        overlay.getchannel("A").point(lambda a: int(a * alpha)),
    )


@lru_cache(None)
def wording(which):
    lay = Image.new("RGBA", (W, H))
    d = ImageDraw.Draw(lay)
    if which == 0:
        d.text(
            (640, 296),
            "You can already do",
            font=font("spacegrotesk", 64, 600),
            anchor="mm",
            fill="white",
        )
        f = font("spacegrotesk", 86, 700)
        x = 640 - f.getlength("all this with Lua.") / 2
        d.text((x, 379), "all this with ", font=f, anchor="lm", fill="white")
        d.text(
            (x + f.getlength("all this with "), 379),
            "Lua.",
            font=f,
            anchor="lm",
            fill="#58efff",
        )
    else:
        f = font("oxanium", 112 if which == 1 else 122, 800)
        s = "NEO SCRIPTS"
        y = 350 if which == 1 else 330
        w = f.getlength(s)
        x = (W - w - 116) / 2
        logo = (
            Image.open(
                "../../versions/shared/fabric/src/main/resources/assets/neoscripts/logo.png"
            )
            .convert("RGBA")
            .resize((114, 114), Image.Resampling.LANCZOS)
        )
        center(lay, logo, x + 44, y - 3)
        d.text((x + 116, y), s, font=f, anchor="lm", fill="#f9ffff")
        if which == 2:
            f = font("spacegrotesk", 43, 600)
            x = 640 - f.getlength("Available on Modrinth") / 2
            d.text((x, 451), "Available on ", anchor="lm", font=f, fill="white")
            d.text(
                (x + f.getlength("Available on "), 451),
                "Modrinth",
                anchor="lm",
                font=f,
                fill="#45f488",
            )
    return lay


def titles(im, t):
    for i, (a, b) in enumerate([(0, 3.54), (3.49, 5.94), (57, 60)]):
        if not a <= t < b:
            continue
        opacity = fadeinout(t, a, b, 0.42 if i != 1 else 0.27)
        lay = wording(i)
        im = Image.blend(
            im,
            Image.new("RGB", im.size, (4, 8, 28)),
            opacity * (0.76 if i == 2 else 0.56),
        )
        paste(im, lay, 0, 20 * (1 - ease((t - a) / 0.45)), opacity)
    return im


snippets = [
    (
        28.08,
        30.91,
        "diamond_3d.lua",
        'textures.relief("item",\n  "minecraft:diamond",\n  diamondDepth)',
        40,
        51,
        21,
    ),
    (
        37.15,
        40.5,
        "mist.lua",
        'ctx.renderShader("world", {\n  source = fragment\n})',
        45,
        510,
        22,
    ),
    (
        41.35,
        44.38,
        "render_model.lua",
        "ctx.renderModel(\n  anchor.x + 3, anchor.y + 1,\n  anchor.z, model, textures,\n  2.2, 75, 0, 0, false, outline\n)",
        34,
        395,
        20,
    ),
    (
        46.13,
        49.34,
        "pizza.lua",
        'content.registerFood(\n  "neoscripts:pizza", pizza\n)',
        40,
        75,
        22,
    ),
    (
        53.03,
        54.94,
        "fireworks.lua",
        "ctx.renderLine(ax,ay,az,\n  bx,by,bz,r,g,b,\n  math.floor(255*fade),3,false)",
        40,
        510,
        20,
    ),
    (
        6.32,
        9.78,
        "orbit_demo.lua",
        'local Orbit =\n  require("orbit", true)',
        853,
        480,
        21,
    ),
    (
        14.24,
        18.79,
        "diamond_ore_aurora.lua",
        'local ok, err = ctx.renderShader(\n  "block_outline", selection\n)',
        48,
        517,
        23,
    ),
    (
        21.3,
        25.39,
        "showcase.lua",
        'r.renderItemStack(x, y, z,\n  "minecraft:diamond", 1, 84, 0.06\n)',
        48,
        517,
        23,
    ),
    (
        32.02,
        35.11,
        "hud_messages.lua",
        'player.title("Stage 2",\n  "Find the exit")',
        47,
        77,
        23,
    ),
]


def code(im, t):
    for a, b, name, s, x, y, size in snippets:
        if not a <= t < b:
            continue
        f = font("jetbrainsmono", size, 550)
        lines = s.splitlines()
        w = int(max(f.getlength(l) for l in lines) + 56)
        h = 75 + len(lines) * 30
        layer = Image.new("RGBA", (w, h))
        d = ImageDraw.Draw(layer)
        d.rounded_rectangle(
            (0, 0, w - 1, h - 1),
            radius=13,
            fill=(4, 9, 25, 237),
            outline=(125, 192, 232, 133),
            width=1,
        )
        d.text(
            (23, 24),
            "<>",
            font=font("jetbrainsmono", 18, 750),
            anchor="lm",
            fill="#4cdeff",
        )
        d.text(
            (58, 24),
            name,
            font=font("jetbrainsmono", 16, 500),
            anchor="lm",
            fill="#bccfe3",
        )
        d.line((1, 46, w - 2, 46), fill=(156, 183, 243, 64))
        cursor = min(len(s), int(max(0, (t - a - 0.09)) * len(s) / 0.72))
        for j, l in enumerate(s[:cursor].split("\n")):
            start = 24
            for piece in re.findall(r'"[^"]*"?|\w+|.', l):
                col = "#ecf1ff"
                if piece.startswith('"'):
                    col = "#ace6a4"
                elif piece in ["local", "true", "false"]:
                    col = "#ed9bff"
                elif piece in [
                    "require",
                    "renderShader",
                    "renderItemStack",
                    "relief",
                    "renderModel",
                    "renderLine",
                    "registerFood",
                    "title",
                ]:
                    col = "#63dfff"
                elif piece.isnumeric():
                    col = "#ffc17b"
                d.text((start, 72 + j * 30), piece, font=f, anchor="lm", fill=col)
                start += f.getlength(piece)
        if cursor < len(s) or t - a < 1.17:
            d.rectangle(
                (start + 2, 61 + j * 30, start + 4, 84 + j * 30), fill="#5ef6ff"
            )
        alpha = fadeinout(t, a, b, 0.29)
        paste(im, layer, x, y + 18 * (1 - alpha), alpha)
    return im


def compose(im, t):
    if 6 <= t < 14:
        im = orbit(im, t - 6)
    if 21 <= t < 28:
        im = hologram(im, t)
    if 28 <= t < 32 or 41 <= t < 53:
        im = feature(im, t)
    if 46 <= t < 53:
        im = pizza_hud(im, t)
    if 53 <= t < 57:
        im = fireworks(im, t)
    if 32 <= t < 37:
        im = hud(im, t - 4)
    im = titles(im, t)
    im = code(im, t)
    for cut in (14, 21, 28, 32, 41, 46, 53):
        if abs(t - cut) < 0.15:
            im = Image.blend(
                im,
                Image.new("RGB", im.size, (193, 243, 255)),
                0.51 * math.exp(-abs(t - cut) * 26),
            )
    fade = fadeinout(t, 0, 60, 0.42)
    if fade < 1:
        im = im.point(lambda i: round(i * fade))
    return im
