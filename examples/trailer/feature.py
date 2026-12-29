"""Additional trailer passes. Geometry is in world units, including item relief."""

import io
import json
import random
from functools import lru_cache
from math import cos, pi, sin
from pathlib import Path

import moderngl as gl
import numpy as np
from lupa.lua53 import LuaRuntime
from PIL import Image, ImageDraw, ImageFilter

from blocks import client, provided
from engine import H, W, ctx, draw, ease, fb, main, matrix, scene, view
from items import center, minecraft_text
from voxel import stage

vm = LuaRuntime(unpack_returned_tuples=True)
l = vm.globals()
vm.execute("""
package.path="./?.lua;../client/?.lua"
package.loaded.textures={relief=function(_,item,fn) relief=fn end}
package.loaded.content={
  createSettings=function(s) return s end,
  registerFood=function(id,s) food=s return id end
}
package.loaded.player={getPos=function() return {x=-2.5,y=3.15,z=.5} end}
function register2DRenderer(fn) end
function registerWorldRenderer(fn) world=fn end
function registerClientTick(fn) tick=fn end
function registerKeyEvent(fn) key=fn end
require("diamond_3d")
require("pizza")
require("render_model")
world({renderModel=function(...) model={...} end})
""")
pizza = Image.open(Path(l.food.texture).name).convert("RGBA")
model = l.model
armor = json.loads((Path("../client") / Path(model[4]).name).read_text())


def game_texture(key):
    return Image.open(
        io.BytesIO(client.read("assets/minecraft/textures/" + key + ".png"))
    ).convert("RGBA")


def texture(im):
    x = ctx.texture(im.size, 4, im.tobytes())
    x.filter = gl.NEAREST, gl.NEAREST
    return x


assets = {
    "skin": texture(game_texture("entity/player/wide/steve")),
    "plain": texture(Image.new("RGBA", (1, 1), "white")),
}
for key, path in model[5].items():
    assets[key] = texture(
        game_texture(path.split(":")[1].removeprefix("textures/").removesuffix(".png"))
    )
prog = ctx.program(
    vertex_shader="""#version 330
in vec3 pos,tint;in vec2 uv;
out vec3 rgb;out vec2 st;
uniform mat4 m;
void main(){gl_Position=m*vec4(pos,1);rgb=tint;st=uv;}""",
    fragment_shader="""#version 330
uniform sampler2D skin; in vec3 rgb;in vec2 st;out vec4 c;
void main(){vec4 v=texture(skin,st);if(v.a<.45)discard;c=vec4(rgb*v.rgb,1);}""",
)


def at(x, y, z):
    a = np.eye(4)
    a[:3, 3] = x, y, z
    return a


def scale(k):
    return np.diag([k, k, k, 1])


def rotate(axis, t):
    m = np.eye(4)
    j = (axis + 1) % 3
    k = (axis + 2) % 3
    m[j, j] = m[k, k] = cos(t)
    m[j, k] = -sin(t)
    m[k, j] = sin(t)
    return m


def vao(a):
    return ctx.vertex_array(
        prog, [(ctx.buffer(np.float32(a)), "3f 3f 2f", "pos", "tint", "uv")]
    )


def paint(geo, mat, skin="plain"):
    assets[skin].use(0)
    prog["m"].value = matrix(mat)
    geo.render()


# Top-left, top-right, bottom-right, bottom-left in the local coordinates of each face.
corners = {
    "south": (2, 6, 4, 0),
    "north": (7, 3, 1, 5),
    "west": (3, 2, 0, 1),
    "east": (6, 7, 5, 4),
    "up": (3, 7, 6, 2),
    "down": (0, 4, 5, 1),
}


def cube(out, lo, hi, faces, color=(1, 1, 1)):
    for name, rect in faces.items():
        u, v, a, b = rect
        light = {
            "south": 1.0,
            "north": 0.74,
            "west": 0.82,
            "east": 0.73,
            "up": 1.13,
            "down": 0.55,
        }[name]
        rgb = [c * light for c in color]
        for j in (0, 1, 2, 0, 2, 3):
            idx = corners[name][j] ^ 1
            xyz = [hi[k] if idx & (4 >> k) else lo[k] for k in range(3)]
            out.append([*xyz, *rgb, *[(u, v), (a, v), (a, b), (u, b)][j]])


def block_data():
    regions = {k: [] for k in ("leggings", "armor")}
    for part in armor["elements"]:
        lo = (np.array(part["from"]) - 8) / 16
        hi = (np.array(part["to"]) - 8) / 16
        for direction, face in part["faces"].items():
            cube(
                regions[face["texture"][1:]],
                lo,
                hi,
                {direction: np.array(face["uv"]) / 16},
            )
    return {k: vao(rows) for k, rows in regions.items()}


@lru_cache(None)
def body(x, y, w, h, d):
    q = {
        "south": (x + d, y + d, w, h),
        "north": (x + 2 * d + w, y + d, w, h),
        "west": (x, y + d, d, h),
        "east": (x + d + w, y + d, d, h),
        "up": (x + d, y, w, d),
        "down": (x + d + w, y, w, d),
    }
    a = []
    cube(
        a,
        (-w / 32, -h / 16, -d / 32),
        (w / 32, 0, d / 32),
        {
            key: (u / 64, v / 64, (u + du) / 64, (v + dv) / 64)
            for key, (u, v, du, dv) in q.items()
        },
    )
    return vao(a)


@lru_cache(None)
def relief(food=False, bites=0):
    a = []
    im = pizza if food else provided("item/diamond.png")
    for y in range(16):
        for x in range(16):
            rgba = im.getpixel((x, y))
            if rgba[3] < 128:
                continue
            if bites and x - y + (x % 3) * 0.65 > 14 - 6 * bites:
                continue
            depth = 0.7 if food else l.relief(x, y, *rgba)
            cube(
                a,
                ((x - 8) / 16, (7 - y) / 16, -depth / 16),
                ((x - 7) / 16, (8 - y) / 16, depth / 16),
                {k: (0, 0, 1, 1) for k in corners},
                np.array(rgba[:3]) / 255.0,
            )
    return vao(a)


armor_geo = block_data()
unitbox = []
cube(
    unitbox,
    [-0.5] * 3,
    [0.5] * 3,
    {k: (0, 0, 1, 1) for k in corners},
    (1.0, 0.61, 0.12),
)
crumb = vao(unitbox)


def player(vp, t):
    s = t - 46
    lift = ease((s - 3.05) / 0.55) * (1 - ease((s - 5.06) / 0.47))
    chew = sin((s - 3.58) * pi * 6)
    root = vp @ at(0.5, 2, 0.5) @ rotate(1, -0.12)
    paint(body(16, 16, 8, 12, 4), root @ at(0, 1.5, 0), "skin")
    paint(body(0, 16, 4, 12, 4), root @ at(-0.126, 0.75, 0), "skin")
    paint(body(16, 48, 4, 12, 4), root @ at(0.126, 0.75, 0), "skin")
    head = (
        root
        @ at(0, 1.5, 0)
        @ rotate(1, -0.16 * (1 - lift))
        @ rotate(0, 0.15 + lift * (0.10 + 0.11 * chew))
        @ at(0, 0.5, 0)
    )
    paint(body(0, 0, 8, 8, 8), head, "skin")
    paint(
        body(32, 48, 4, 12, 4),
        root @ at(0.38, 1.5, 0) @ rotate(2, 0.075) @ rotate(0, 0.09 * sin(t * 3)),
        "skin",
    )
    arm = (
        root
        @ at(-0.38, 1.45, 0)
        @ rotate(1, 0.17 + 0.36 * lift)
        @ rotate(
            0,
            -1.06
            - 0.39 * lift
            + 0.94 * ease((s - 5.16) / 0.44)
            + 0.067 * chew * lift
            + 0.07 * sin(3 * s) * (1 - lift),
        )
        @ at(0, 0.055, 0)
    )
    paint(body(40, 16, 4, 12, 4), arm, "skin")
    if s < 5.13:
        hold = (
            arm
            @ at(0, -0.68, 0.16)
            @ rotate(0, 1.08 + lift * 0.35)
            @ rotate(2, -0.44 - 0.22 * lift)
        )
        paint(
            relief(True, sum(s > when for when in (3.68, 4.27, 4.87))),
            hold @ scale(0.55 - 0.20 * lift),
            "plain",
        )
    rng = random.Random(741)
    for n in range(6):
        age = s - 3.53 - n * 0.31
        if not 0 <= age < 0.57:
            continue
        for j in range(9):
            x = -0.09 + rng.uniform(-0.94, 0.97) * age
            y = 1.58 + rng.uniform(0.15, 1.12) * age - 4.1 * age**2
            z = 0.43 + rng.uniform(0.3, 1.46) * age
            paint(
                crumb,
                root
                @ at(x, y, z)
                @ rotate(2, rng.random() + age * 6)
                @ scale(rng.uniform(0.018, 0.049) * (1 - age)),
            )


def feature(im, t):
    _, eye, aim, fov = stage(t)
    vp = view(eye, aim, fov)
    main.use()
    main.clear()
    ctx.enable(gl.DEPTH_TEST)
    if t < 32:
        shadow = Image.new("L", im.size)
        shadow_draw = ImageDraw.Draw(shadow)
        for width, depth, alpha in (
            (0.42, 0.235, 38),
            (0.31, 0.18, 75),
            (0.2, 0.14, 118),
        ):
            ellipse = []
            for theta in np.arange(0, 2 * pi, 0.1):
                q = vp @ [0.5 + width * cos(theta), 2.002, 0.5 + depth * sin(theta), 1]
                ellipse.append(((q[0] / q[3] + 1) * W / 2, (1 - q[1] / q[3]) * H / 2))
            shadow_draw.polygon(ellipse, fill=alpha)
        im.paste(
            (18, 17, 28), (0, 0, W, H), shadow.filter(ImageFilter.GaussianBlur(12))
        )
        # Keep the original sprite on the ground, with real per-pixel Z relief.
        paint(relief(), vp @ at(0.5, 2.38, 0.5) @ rotate(1, 0.09) @ scale(0.86))
    elif t < 46:
        m = (
            vp
            @ at(model[1], model[2], model[3])
            @ scale(model[6] * ease((t - 41) / 0.44))
        )
        for name, obj in armor_geo.items():
            paint(obj, m, name)
    else:
        player(vp, t)
    ctx.disable(gl.DEPTH_TEST)
    foreground = Image.frombytes("RGBA", (W, H), main.read(components=4)).transpose(
        Image.Transpose.FLIP_TOP_BOTTOM
    )
    if 41 <= t < 46:
        tip = model[11]
        scene.use(0)
        outline_pass.use()
        outline_pass.clear()
        outline_buf.bind_to_uniform_block(0)
        outline_buf.write(
            np.float32(
                [0, 0, W, H, *tip.params.values(), *tip.color.values(), 0, 0, 0, 0]
            )
        )
        draw(tip.source)
        edge = Image.frombytes(
            "RGBA", (W, H), outline_pass.read(components=4)
        ).transpose(Image.Transpose.FLIP_TOP_BOTTOM)
        im.paste(edge, mask=edge.getchannel("A"))
    im.paste(foreground, mask=foreground.getchannel("A"))
    return im


outline_pass, outline_tex = fb(fmt="f1")
outline_buf = ctx.buffer(reserve=64)

vm.execute("""
package.loaded.player.getPos=function() return {x=.5,y=6,z=10} end
require("fireworks")
function linesAt(seconds, emit)
   key(75,"Press")
   for i=1,math.floor(seconds*20+.5) do tick() end
   world({renderLine=emit})
end
""")


def fireworks(im, t):
    _, eye, aim, fov = stage(t)
    vp = view(eye, aim, fov)
    lines = []
    l.linesAt(t - 53, lambda *a: lines.append(a))
    if not lines:
        return im
    rows = np.asarray(lines)
    pos = rows[:, :6].reshape(-1, 3)
    v = pos @ vp[:, :3].T + vp[:, 3]
    coords = ((v[:, :2] / v[:, 3:] + [1, -1]) * [W / 2, -H / 2]).reshape(-1, 4)
    layer = Image.new("RGB", (W, H))
    d = ImageDraw.Draw(layer)
    for (x, y, u, w), row in zip(coords, rows):
        color = row[6:9] * row[9] / 255
        d.line((x, y, u, w), fill=tuple(color.astype(int)), width=int(row[10]))
        d.rectangle(
            (u - 2, w - 2, u + 2, w + 2),
            fill=tuple(np.minimum(255, color * 1.35 + row[9] * 0.37).astype(int)),
        )
    from PIL import ImageChops

    glow = (
        layer.resize((W // 2, H // 2))
        .filter(ImageFilter.GaussianBlur(4))
        .resize((W, H))
    )
    return ImageChops.add(
        ImageChops.add(im, glow.point(lambda x: min(255, x * 3))), layer
    )


def pizza_hud(im, t):
    bar = Image.new("RGBA", (196, 44))
    center(bar, provided("hud/hotbar.png"), 98, 32)
    center(bar, provided("hud/hotbar_selection.png"), 98, 32)
    for i, name in enumerate(
        [
            "diamond_sword",
            "diamond_pickaxe",
            "bow",
            "water_bucket",
            None,
            "compass_00",
            "bread",
            "diamond",
            "ender_pearl",
        ]
    ):
        if name:
            center(bar, provided("item/" + name + ".png"), 18 + i * 20, 32)
        elif t < 51.13:
            center(bar, pizza, 98, 32)
    for i in range(10):
        center(bar, provided("hud/heart/container.png"), 12 + 8 * i, 11)
        center(bar, provided("hud/heart/full.png"), 12 + 8 * i, 11)
        center(bar, provided("hud/food_empty.png"), 184 - 8 * i, 11)
        if i < 8 or t > 51.13:
            center(
                bar,
                provided("hud/food_full.png"),
                184 - 8 * i,
                11 - (2 if i >= 8 and t < 51.38 else 0),
            )
    center(im, bar.resize((588, 132), Image.Resampling.NEAREST), W / 2, H - 65)
    if t < 49.15:
        center(im, minecraft_text(l.food.name, 3), W / 2, H - 143)
    return im
