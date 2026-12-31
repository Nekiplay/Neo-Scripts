from functools import lru_cache
from math import pi, sin

import moderngl as gl
import numpy as np
from PIL import Image

from blocks import model, provided
from engine import H, W, ctx, draw, ease, g, main, matrix, tex, view
from voxel import stage


def minecraft_text(s, k=3, color=(255, 255, 255)):
    atlas = provided("font/ascii.png")
    out = Image.new("RGBA", (len(s) * 8 + 2, 11))
    x = 0
    for c in s:
        if c == " ":
            x += 4
            continue
        i, j = (ord(c) % 16) * 8, (ord(c) // 16) * 8
        mask = atlas.crop((i, j, i + 8, j + 8)).getchannel("A")
        width = mask.getbbox()[2]
        out.paste(tuple(v // 4 for v in color), (x + 1, 2, x + 9, 10), mask)
        out.paste(color, (x, 1, x + 8, 9), mask)
        x += width + 1
    return out.crop((0, 0, x + 1, 11)).resize(
        ((x + 1) * k, 11 * k), Image.Resampling.NEAREST
    )


def center(im, item, x, y):
    im.paste(
        item,
        (round(x - item.width * 0.5), round(y - item.height * 0.5)),
        item.getchannel("A"),
    )


def genitem():
    path = model("item/diamond")["textures"]["layer0"].split(":")[-1]
    a = np.asarray(provided(path + ".png"))
    result = []
    for j, i in zip(*np.where(a[:, :, 3] > 127)):
        for ax in range(3):
            for side in (-1, 1):
                if ax != 2:
                    u, v = (j, i + side) if ax == 0 else (j - side, i)
                    if 0 <= u < 16 and 0 <= v < 16 and a[u, v, 3] > 127:
                        continue
                for l, h in [(-1, -1), (-1, 1), (1, 1), (-1, -1), (1, 1), (1, -1)]:
                    pos = (
                        np.array([i - 7.5, 7.5 - j, 0])
                        + np.roll([l, h, side], ax + 1) * 0.5
                    ) / 16
                    result.append(
                        [*pos, *((a[j, i, :3] / 255.0) * ([0.64, 0.8, 1.0][ax]))]
                    )
    return np.float32(result)


gp = ctx.program(
    vertex_shader="""#version 330
uniform mat4 vp;uniform float angle,scale;uniform vec3 center;
in vec3 xyz,colour;out vec3 tint;
void main(){
float s=sin(angle),c=cos(angle);mat3 rot=mat3(c,0.,s,0.,1.,0.,-s,0.,c);
tint=colour;gl_Position=vp*vec4(center+scale*rot*xyz,1.);
}""",
    fragment_shader="""#version 330
in vec3 tint;out vec4 c;
void main(){c=vec4(tint,1.);}""",
)
geo = ctx.vertex_array(gp, [(ctx.buffer(genitem()), "3f 3f", "xyz", "colour")])


def hologram(im, t):
    _, eye, aim, fov = stage(t)
    vp = view(eye, aim, fov)
    s = t - 21
    v = g.item
    z = ease((s - 0.27) / 0.54)
    position = (v[1], 4 + v[2] - 65 + v[7] * sin(s * 3) - (1 - z) * 0.6, v[3])
    main.use()
    main.clear()
    tex.write(im.transpose(Image.Transpose.FLIP_TOP_BOTTOM).tobytes("raw", "RGBX"))
    tex.use(0)
    ctx.disable(gl.BLEND | gl.DEPTH_TEST)
    draw("""#version 330
in vec2 texCoord;out vec4 c;uniform sampler2D pic;
void main(){c=texture(pic,texCoord);}""")
    ctx.enable(gl.DEPTH_TEST)
    for k, val in dict(
        vp=matrix(vp), center=position, angle=s * v[6] * pi / 180 - 0.68, scale=z * v[5]
    ).items():
        gp[k].value = val
    geo.render()
    ctx.disable(gl.DEPTH_TEST)
    im = Image.frombytes("RGB", (W, H), main.read(components=3)).transpose(
        Image.Transpose.FLIP_TOP_BOTTOM
    )
    if s > 0.68:
        name = g.label
        q = vp @ [name[1], 4 + name[2] - 65, name[3], 1]
        xy = q[:2] / q[3] * 0.5 + 0.5
        txt = minecraft_text(name[4], 3, tuple(name[i] for i in [6, 7, 8]))
        plate = Image.new("RGBA", (txt.width + 14, txt.height + 3), (5, 9, 13, 135))
        center(plate, txt, plate.width / 2, plate.height / 2)
        plate.putalpha(
            plate.getchannel("A").point(lambda a: int(a * ease((s - 0.68) / 0.25)))
        )
        center(im, plate, xy[0] * W, (1 - xy[1]) * H)
    return im


@lru_cache(None)
def hotbar():
    base = Image.new("RGBA", (196, 30))
    center(base, provided("hud/hotbar.png"), 98, 18)
    center(base, provided("hud/hotbar_selection.png"), 38, 18)
    for i, name in enumerate(
        [
            "diamond_sword",
            "diamond_pickaxe",
            "bow",
            "water_bucket",
            "golden_apple",
            "compass_00",
            "bread",
            "diamond",
            "ender_pearl",
        ]
    ):
        center(base, provided("item/" + name + ".png"), 18 + i * 20, 18)
    return base.resize((588, 90), Image.Resampling.NEAREST)


def hud(im, t):
    center(im, hotbar(), W / 2, H - 44)
    aim = provided("hud/crosshair.png")
    if not 29.45 < t < 32.45:
        center(im, aim.resize((39, 39), Image.Resampling.NEAREST), W / 2, H / 2)
    if t > 29.45:
        layer = Image.new("RGBA", im.size)
        center(layer, minecraft_text(g.title, 10), W / 2, H * 0.432)
        center(layer, minecraft_text(g.subtitle, 5), W / 2, H * 0.54)
        center(layer, minecraft_text(g.bar, 3), W / 2, H - 120)
        fade = ease((t - 29.45) / 0.32) * (1 - ease((t - 31.83) / 0.61))
        im.paste(layer, mask=layer.getchannel("A").point(lambda a: round(a * fade)))
    return im
