from functools import lru_cache

import moderngl as gl
import numpy as np
from PIL import Image, ImageDraw, ImageFont

from engine import H, W, ctx, draw, ease, g, lua, output, scene, tex


@lru_cache(None)
def font(name, size, w):
    f = ImageFont.truetype("build/" + name + ".ttf", int(size))
    f.set_variation_by_axes([w])
    return f


def measure(txt, a, b, s):
    return font("spacegrotesk", s, 600).getlength(txt), s


def rgba(*a):
    return tuple(max(0, min(255, round(x))) for x in a)


def label(x, y, s, r, g, b, a, effect, size):
    f = font("spacegrotesk", size, 600)
    d.text((x, y + size * 0.51), s, font=f, anchor="lm", fill=rgba(r, g, b, a))


def circle(x, y, rad, r, g, b, a, _, pen=None):
    c = rgba(r, g, b, a)
    d.ellipse(
        (x - rad, y - rad, x + rad, y + rad),
        fill=c if pen == None else None,
        outline=c,
        width=round(pen or 1),
    )


def line(x, y, xx, yy, r, g, b, a, pen):
    d.line((x, y, xx, yy), fill=rgba(r, g, b, a), width=round(pen))


def poly(points, r, g, b, a, _, pen):
    d.line(
        [(v.x, v.y) for v in points.values()],
        fill=rgba(r, g, b, a),
        width=round(pen),
        joint="curve",
    )


ubo = ctx.buffer(reserve=64)


def shader(src, x, y, w, h, tab):
    ubo.bind_to_uniform_block(0)
    ubo.write(
        np.float32(
            [
                x,
                H - y - h,
                w,
                h,
                *tab.params.values(),
                *tab.color.values(),
                tab.radius or 0,
                0,
                0,
                0,
            ]
        )
    )
    draw(src)
    return True


ui = lua.eval('require("imgui")')
ui.calcTextSize = measure
for name, fn in dict(
    renderText=label,
    renderLine=line,
    renderFilledCircle=circle,
    renderCircle=circle,
    renderPolyline=poly,
    renderShader=shader,
).items():
    ui.dl[name] = fn
lua.execute('require("orbit_demo");gui({screenWidth=width,screenHeight=height})')


def pointer(s):
    stages = [
        (0, 0, 0),
        (0.72, 0, 0),
        (1.6, -0.161, -0.094),
        (2.48, -0.161, -0.094),
        (3.25, -0.31, -0.18),
        (3.96, -0.31, -0.18),
        (4.36, -0.24, -0.14),
        (5.16, -0.37, -0.068),
        (5.6, -0.37, -0.068),
        (6.16, -0.266, -0.274),
        (6.73, -0.266, -0.274),
        (7.22, 0, 0),
        (9, 0, 0),
    ]
    for (a, x, y), (b, u, v) in zip(stages, stages[1:]):
        if a <= s <= b:
            z = ease((s - a) / (b - a))
            return W / 2 + H * (x + (u - x) * z), H / 2 + H * (y + (v - y) * z)


last = -1


def orbit(im, s):
    global last, d
    overlay = Image.new("RGBA", (W, H))
    d = ImageDraw.Draw(overlay)
    if last < 0:
        g.key(79)
    g.now = s
    g.mx, g.my = pointer(s)
    output.use()
    tex.write(im.transpose(Image.Transpose.FLIP_TOP_BOTTOM).tobytes("raw", "RGBX"))
    scene.use(0)
    ctx.enable(gl.BLEND)
    ctx.blend_func = gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA
    g.draw()
    ctx.disable(gl.BLEND)
    for tt, b in [(2.13, 1), (3.78, 1), (6.37, 0), (7.36, 0)]:
        if last < tt <= s:
            g.click(b, "Press", g.mx, g.my)
            g.click(b, "Release", g.mx, g.my)
            g.tick()
        if 0 < s - tt < 0.41:
            f = (s - tt) / 0.41
            circle(g.mx, g.my, 8 + 30 * f, 196, 255, 255, 255 * (1 - f), 0, 2)
    if 0.45 < s < 7.7:
        circle(g.mx, g.my, 6, 0, 10, 36, 255, 0)
        circle(g.mx, g.my, 4, 255, 255, 255, 255, 0)
    last = s
    base = Image.frombytes("RGB", (W, H), output.read(components=3)).transpose(
        Image.Transpose.FLIP_TOP_BOTTOM
    )
    base.paste(overlay, mask=overlay.getchannel("A"))
    return Image.blend(im, base, 1 - ease((s - 7.5) / 0.43))
