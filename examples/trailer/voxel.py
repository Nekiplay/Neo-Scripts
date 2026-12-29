from functools import lru_cache
from math import cos, sin

import moderngl as gl
import numpy as np

from blocks import atlas, surfaces
from engine import (
    aurora,
    ctx,
    draw,
    ease,
    finish,
    main,
    matrix,
    motes,
    points,
    randomtex,
    ref,
    refl,
    skypass,
    skytex,
    view,
    water,
)

im = atlas()
tiles = ctx.texture(im.size, 4, im.tobytes())
tiles.build_mipmaps(0, 4)
tiles.filter = gl.NEAREST_MIPMAP_LINEAR, gl.NEAREST
sv = """#version 330
uniform mat4 vp;uniform float flip;
in vec3 xyz,light;in vec2 uv;in float mat;
out vec3 pos,shade;out vec2 tex;flat out int id;
void main(){
pos=xyz;gl_Position=vp*vec4(xyz*vec3(1,flip,1),1);tex=uv;id=int(mat);shade=light;
}"""
sf = """#version 330
in vec3 pos,shade;in vec2 tex;flat in int id;
uniform vec3 eye;uniform sampler2D tiles;uniform float cave,day;
out vec4 c;
void main(){
vec4 pix=texture(tiles,vec2((float(id)+tex.x)/20.,tex.y));
if(pix.a<.4)discard;
vec3 col=pix.rgb*shade; if(id==10)col*=1.24;
if(id==19||id==18)col=pix.rgb*1.35;
float dist=length(pos-eye);
vec3 fog=mix(vec3(.33,.31,.59),vec3(.76,.863,.97),day);
if(cave>.5)fog=vec3(.153,.138,.22);
float f=1.-exp(-pow(dist*mix(.026,.056,cave),2.2));
c=vec4(mix(col,fog,min(.965,f)),id==10?1.:0.);
}"""
bp = ctx.program(vertex_shader=sv, fragment_shader=sf)


@lru_cache(None)
def vox(kind):
    data, lamps = surfaces(kind)
    return ctx.vertex_array(
        bp, [(ctx.buffer(data.tobytes()), "3f 2f 3f 1f", "xyz", "uv", "light", "mat")]
    ), lamps


def stage(t):
    if t < 14 or t >= 33:
        b = min(t, 14) if t < 33 else t - 30
        a = ease(b / 5.5)
        return (
            "lake",
            (1.38 - 0.105 * b, 4.35 - 0.13 * b, 14.9 - 0.56 * b),
            (0.1, 14.0 - a * 10.39, -4),
            65 - a * 3,
        )
    if t < 21:
        b = (t - 14) / 7
        a = -0.52 + 1.22 * b
        r = 6.0 - 2.17 * b
        return (
            "mine",
            (0.5 + sin(a) * r, 3.18 - 0.6 * b, 0.5 + cos(a) * r),
            (0.5, 1.99, 0.51),
            60.0 - b * 8,
        )
    if t < 28:
        b = (t - 21) / 7
        a = 0.76 - 1.11 * b
        r = 4.9 - 2.29 * b
        return (
            "altar",
            (0.5 + sin(a) * r, 4.34 - 0.72 * b, 0.5 + cos(a) * r),
            (0.5, 3.72 + 0.35 * b, 0.5),
            61.0 - b * 10,
        )
    b = (t - 28) / 5
    return (
        "gate",
        (0.5 + 0.037 * cos(46 * b), 3.62 + 0.044 * sin(b * 46), 9.0 - 15 * b),
        (0.5, 3.66, -12.0),
        73.0,
    )


def frame(t):
    kind, eye, aim, fov = stage(t)
    vp = view(eye, aim, fov)
    mi = matrix(np.linalg.inv(vp))
    mv = matrix(vp)
    mesh, lamps = vox(kind)
    randomtex.use(1)
    skytex.use(0)
    tiles.use(3)
    day = float(kind in ("altar", "gate"))
    for flip, frame in [(-1, ref), (1, main)] if kind != "mine" else [(1, main)]:
        frame.use()
        frame.clear(0.065, 0.05, 0.144, 0)
        ctx.disable(gl.DEPTH_TEST | gl.BLEND)
        if kind != "mine":
            draw(skypass, inv=mi, eye=eye, noiseTex=1, t=t, flip=flip, day=day)
        ctx.enable(gl.DEPTH_TEST)
        for k, v in dict(
            vp=mv, flip=flip, eye=eye, tiles=3, cave=float(kind == "mine"), day=day
        ).items():
            bp[k].value = v
        mesh.render()
        if flip == 1 and kind != "mine":
            refl.use(2)
            draw(water, inv=mi, vp=mv, eye=eye, noiseTex=1, ref=2, t=t)
    ctx.enable(gl.BLEND | gl.PROGRAM_POINT_SIZE)
    ctx.blend_func = gl.ONE, gl.ONE
    points["vp"].value = mv
    points["t"].value = t
    motes(kind, tuple(lamps)).render(gl.POINTS)
    ctx.disable(gl.DEPTH_TEST | gl.BLEND)
    if kind == "mine":
        aurora(t)
    return finish(t)
