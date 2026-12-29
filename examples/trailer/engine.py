import math
import random
from functools import lru_cache
from math import pi

import moderngl as gl
import numpy as np
from lupa.lua53 import LuaRuntime
from PIL import Image

W, H = 1280, 720
ctx = gl.create_standalone_context(backend="egl")
lua = LuaRuntime(unpack_returned_tuples=True)
g = lua.globals()
lua.execute("""
package.path="./?.lua;../client/?.lua"
math.atan2=math.atan
keys={}
function registerKeyEvent(f) table.insert(keys,f) end
function key(k) for _,fn in ipairs(keys) do fn(k,"Press") fn(k,"Release") end end
function registerWorldRenderer(fn) wr=fn end
function shader(id,v) source=v.source return true end
function registerMouseButtonEvent(f) click=f end
function registerClientTick(f) tick=f end
function registerImGuiRenderEvent(f) draw=f end
function register2DRenderer(f) gui=f end
function registerUnloadCallback(f) end
package.loaded.player={inventory={isAnyScreenOpened=function() return false end},entity={},input={grabMouse=function()return true end,ungrabMouse=function()end},title=function(a,b) title=a subtitle=b end,actionBar=function(b) bar=b end}
package.loaded.imgui={dl={},getTime=function() return now end,getDisplaySize=function()return width,height end,getMousePos=function()return mx,my end}
function sourceFor(name) require(name) wr({renderShader=shader}) return source end
""")
sky = g.sourceFor("sky_stars")
ore = g.sourceFor("diamond_ore_aurora")
lua.execute(
    'require("showcase");wr({renderItemStack=function(...) item={...} end,renderText=function(...) label={...} end});require("hud_messages"); key(296)'
)
g.width = W
g.height = H
ortho = """#version 330
out vec2 texCoord;
void main(){texCoord=vec2((gl_VertexID<<1)&2,gl_VertexID&2);gl_Position=vec4(texCoord*2-1,0,1);}"""


@lru_cache(None)
def screen(frag):
    p = ctx.program(vertex_shader=ortho, fragment_shader=frag)
    return p, ctx.vertex_array(p, [])


def draw(frag, **kw):
    p, a = screen(frag)
    for k, v in kw.items():
        if k in p:
            p[k].value = v
    a.render(vertices=3)


def fb(w=W, h=H, depth=False, fmt="f2"):
    t = ctx.texture((w, h), 4, dtype=fmt)
    return ctx.framebuffer([t], ctx.depth_texture((w, h)) if depth else None), t


main, scene = fb(depth=True)
main.depth_attachment.compare_func = ""
ref, refl = fb(W // 2, H // 2, True)
output, tex = fb(fmt="f1")


def noise(n):
    rng = np.random.default_rng(16)
    t = ctx.texture((n, n), 3, rng.integers(0, 256, (n, n, 3), dtype="u1").tobytes())
    t.build_mipmaps()
    return t


randomtex = noise(256)
stars, skytex = fb(3072, 1536)
stars.use()
randomtex.use()
draw(sky)
skytex.build_mipmaps()


def unit(v):
    return v / np.linalg.norm(v)


def view(eye, target, fov):
    f = unit(np.subtract(target, eye))
    r = unit(np.cross(f, [0, 1, 0]))
    up = np.cross(r, f)
    v = np.eye(4)
    v[:3, :3] = [r, up, -f]
    v[:3, 3] = -v[:3, :3] @ eye
    h = 1 / math.tan(fov * pi / 360)
    return (
        np.array(
            [[h * H / W, 0, 0, 0], [0, h, 0, 0], [0, 0, -1.001, -0.15], [0, 0, -1, 0]]
        )
        @ v
    )


def matrix(m):
    return tuple(m.T.flatten())


skypass = """#version 330
in vec2 texCoord; out vec4 c;
uniform mat4 inv;uniform vec3 eye;uniform sampler2D sky,noiseTex;uniform float t,flip,day;
float n(vec2 p){return texture(noiseTex,p/256.).x;}
float fbm(vec2 p){return n(p)*.5+n(p*2.15)*.25+n(p*4.32)*.15+n(p*8.67)*.1;}
void main(){
vec4 wp=inv*vec4(texCoord*2.-1.,0,1);
vec3 d=normalize(wp.xyz/wp.w-eye);d.y*=flip;
vec2 p=vec2(atan(d.x,-d.z),asin(d.y));float h=max(0.,d.y);
vec2 uv=p*vec2(.79,.88)+.5;
vec3 s=texture(sky,uv).rgb;
float a=fbm(p*5.+vec2(.03*t,0.));
vec3 col=mix(vec3(.073,.046,.255),vec3(.29,.27,.68),exp(-3.2*h));
col=mix(col,vec3(1.,.47,.56),exp(-10.*h)*.89);
col+=vec3(.49,.24,.1)*exp(-25.*h);
col+=s*.51;
float curve=p.y-.4-.18*sin(3.*p.x+t*.13)-.24*(a-.5);
float glow=exp(-abs(curve)*6.)*(.25+.75*fbm(p*vec2(52.,3.)+t*.13));
col+=mix(vec3(.44,.07,.45),vec3(.03,.85,.77),smoothstep(-.4,.4,sin(p.x*3.+t*.2)))*glow*.32;
float cloud=fbm(floor((p+vec2(.004*t,0.))*270.)/270.*vec2(7.,58.));
col=mix(col,vec3(.98,.56,.78),smoothstep(.59,.65,cloud)*.36*exp(-h*4.));
vec2 moon=(p-vec2(-.39,.398));
float r=length(moon);
col+=vec3(.47,.81,1.)*(.4*exp(-9.*r)+.52*exp(-33.*r));
vec2 m=floor(moon*230.)/230.;
if(max(abs(m.x),abs(m.y))<.055)col=vec3(1.33,1.66,1.74)*(.88+.3*n(floor(m*65.)));

vec3 light=mix(vec3(.65,.817,1.),vec3(.25,.535,.95),sqrt(h));
vec2 coord=floor(d.xz*2.7/max(.03,h)+vec2(.07*t,0.));
if(n(floor(coord*.33))>.66&&h>.07)light=mix(light,vec3(1.),.78);
c=vec4(mix(col,light,day),1.);
}"""
water = """#version 330
in vec2 texCoord; out vec4 c;
uniform mat4 inv,vp;uniform vec3 eye;uniform sampler2D ref,noiseTex;uniform float t;
void main(){
vec4 wp=inv*vec4(texCoord*2.-1.,0,1);vec3 d=normalize(wp.xyz/wp.w-eye);
if(d.y>=0.)discard;
vec3 p=eye-d*(eye.y/d.y);vec4 proj=vp*vec4(p,1.);
gl_FragDepth=.5+.5*proj.z/proj.w;
vec2 uv=p.xz*vec2(.72,4.);
vec2 wave=texture(noiseTex,(uv+vec2(.82*t,t*.67))/256.).xy-.5;
wave+=.4*texture(noiseTex,(uv*3.1-vec2(t*.54,t*.97))/256.).xy-.2;
vec3 mir=texture(ref,texCoord+wave*vec2(.009,.049)).rgb;
vec3 col=mir*vec3(.69,.78,.9)+vec3(.018,.056,.079)+vec3(.22,.46,.52)*smoothstep(.41,.69,wave.x);
c=vec4(col,0.);
}"""
post = """#version 330
in vec2 texCoord;out vec4 c;
uniform sampler2D src;
uniform float t,flash,fade;
void main(){
vec2 p=texCoord;
vec3 col=textureLod(src,p,0.).rgb;
vec3 haze=textureLod(src,p,4.).rgb*.46+textureLod(src,p,6.).rgb*.32+textureLod(src,p,2.).rgb*.22;
col+=max(vec3(0.),haze-.42)*.19;
col=col*1.025-.025; col=mix(vec3(dot(col,vec3(.26,.64,.1))),col,1.01);
col*=1.05-.72*dot(p-.5,p-.5);
col+=flash*vec3(.64,.94,1.);
col+=.013*(fract(52.982*fract(dot(gl_FragCoord.xy+floor(t*24.),vec2(.06711056,.00583715))))-.5);
c=vec4(fade*col,1.);
}"""
starvs = """#version 330
in vec3 origin,colour;in float size;uniform mat4 vp;uniform float t;
out vec3 tint;
void main(){
vec3 p=origin;float s=abs(size);
if(size<0.){p+=vec3(sin(t*.6+p.z)*.32,.42*sin(t*.79+p.x)+.31*t,cos(t*.53+p.y)*.4);p.y=mod(p.y,7.);
s*=.65+.35*sin(t*2.+origin.z*123.);}
vec4 q=vp*vec4(p,1.);gl_Position=q;
tint=colour;
gl_PointSize=clamp(s/q.w,1.,240.);
}"""
starfs = """#version 330
in vec3 tint;out vec4 c;
void main(){
vec2 p=gl_PointCoord*2.-1.;
float d=length(p);
if(d>=1.)discard;
float a=exp(-d*d*5.)*.18+exp(-d*13.)*.95;
c=vec4(a*tint,0.);
}"""
points = ctx.program(vertex_shader=starvs, fragment_shader=starfs)


@lru_cache(None)
def motes(kind, lamps):
    pts = [[x, y, z, 1.15, 0.42, 0.109, 960 * s * W / 1280] for x, y, z, s in lamps]
    rng = random.Random(44)
    u = rng.uniform
    for i in range(360):
        pts.append(
            [
                u(-12, 12),
                u(0, 7),
                u(-9, 12),
                *rng.choice([(1.9, 0.92, 0.35), (0.26, 1.37, 1.8), (1.2, 0.56, 0.67)]),
                -u(28, 128) * W / 1280,
            ]
        )
    buf = ctx.buffer(np.float32(pts))
    return ctx.vertex_array(points, [(buf, "3f 3f 1f", "origin", "colour", "size")])


effect, etex = fb()


def aurora(t):
    effect.use()
    scene.use(0)
    p, _ = screen(ore)
    u = ctx.buffer(reserve=96)
    u.bind_to_uniform_block(0)
    data = np.zeros(24, "f")
    data[8:10] = W, H
    data[11] = t / 1200
    u.write(data)
    draw(ore)
    main.use()
    etex.use(0)
    ctx.enable(gl.BLEND)
    ctx.blend_func = gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA
    draw(
        """#version 330
in vec2 texCoord;out vec4 c;uniform sampler2D f;uniform float onset;
void main(){c=texture(f,texCoord); c.a*=onset;}""",
        onset=min(0.79, max(0.0, (t - 16.05) * 2)),
    )
    ctx.disable(gl.BLEND)
    u.release()


def finish(t, flash=0, fade=1):
    output.use()
    ctx.disable(gl.BLEND | gl.DEPTH_TEST)
    scene.build_mipmaps(0, 6)
    scene.use(0)
    draw(post, t=t, flash=flash, fade=fade)
    return Image.frombytes("RGB", (W, H), output.read(components=3)).transpose(
        Image.Transpose.FLIP_TOP_BOTTOM
    )


fps = 24


def ease(t):
    t = min(1.0, max(0.0, t))
    return t * t * (3 - 2 * t)


# fog.lua expects a reversed Z buffer. Convert this camera's projection to that convention.
fog = g.sourceFor("mist")
distance_pass, reverse_z = fb()


def apply_fog(t):
    distance_pass.use()
    main.depth_attachment.use(0)
    draw("""#version 330
        uniform sampler2D camera;
        in vec2 texCoord;
        out vec4 c;
        void main(){
            float d=texture(camera,texCoord).r;
            c=vec4((1.0005-d)/1.5,0,0,1);
        }""")
    effect.use()
    scene.use(0)
    reverse_z.use(1)
    draw(fog, InSampler=0, DepthSampler=1)
    main.use()
    etex.use(0)
    ctx.enable(gl.BLEND)
    ctx.blend_func = gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA
    draw(
        """#version 330
        uniform sampler2D mist;
        uniform float amount;
        in vec2 texCoord;
        out vec4 c;
        void main(){c=vec4(texture(mist,texCoord).rgb,amount);}""",
        amount=ease((t - 37.45) / 1.05),
    )
    ctx.disable(gl.BLEND)
