local imgui = require("imgui")
local text = require("orbit_text")

local view = {}
local dl = imgui.dl
local cos, sin, min, max, floor = math.cos, math.sin, math.min, math.max, math.floor
local tau = math.pi * 2

-- The two palette entries fit exactly in a float each, leaving room for
-- the live control values without recompiling GLSL when the theme changes.
local function rgb(c)
    return floor(c[1]) * 65536 + floor(c[2]) * 256 + floor(c[3])
end

local shared = [[
#version 330
layout(std140) uniform Shader2D {
    vec4 rect;
    vec4 params;
    vec4 color;
    vec4 shape;
};
uniform sampler2D InSampler;
in vec2 texCoord;
out vec4 fragColor;
const float TAU = 6.28318530718;
vec3 palette(float n) {
    return mod(floor(n / vec3(65536., 256., 1.)), 256.) / 255.;
}
float line(float d, float halfWidth) {
    return 1. - smoothstep(halfWidth - .7, halfWidth + .7, abs(d));
}
]]

local sky = shared .. [[
vec3 seed(vec2 p) {
    vec3 n = fract(p.xyx * vec3(.1031, .1030, .0973));
    n += dot(n, n.yzx + 33.33);
    return fract((n.xxy + n.yxx) * n.zyx);
}
float stars(vec2 p, float t, float pitch) {
    vec3 s = seed(floor(p / pitch));
    vec2 d = (fract(p / pitch) - .16 - .68 * s.xy) * pitch;
    float light = .55 + .45 * sin(t * (.6 + s.y) + s.x * TAU);
    float core = exp(-dot(d,d) / (.22 + s.z * .74));
    vec2 rays = exp(-abs(d) * 2.8 - abs(d.yx) * .32);
    float glint = smoothstep(.91, 1., s.z) * (rays.x + rays.y);
    return (core + glint) * s.z * (.4 + light);
}
void main() {
    vec2 p = texCoord * vec2(textureSize(InSampler, 0)) - rect.xy - rect.zw * .5;
    float t = params.x;
    float r = length(p);
    float wheel = params.y * rect.w;
    float hub = params.z * rect.w;
    float power = color.z;
    vec3 navy = palette(color.x), cyan = palette(color.y);
    vec2 uv = p / rect.w;
    float path = uv.y - .38 * uv.x + .09 * sin(uv.x * 5. + t * .08);
    float mist = exp(-path * path * 14.) * (.7 + .25 * cos(uv.x * 12. - t * .12));
    vec3 bg = navy * (.34 + .6 * mist);
    bg += cyan * power * (.05 * mist + .13 * exp(-abs(r - wheel) * 10. / wheel));
    float alpha = .74;
    if (params.w > 0.) {
        vec2 plane = p * 900. / rect.w;
        float f = stars(plane + t * vec2(.45, -.25), t, 32.) * .57
                + stars(plane.yx - t * vec2(.64, .24), t, 78.);
        bg += mix(cyan, vec3(1.), .7) * f * power;
        alpha += min(.25, f * power);
    }
    // Inclined tracks, each with a small moving point of light.
    if (r > wheel && r < 2.45 * wheel) {
        vec2 ellipse = mat2(.925, -.38, .38, .925) * p;
        for (int i = 0; i < 2; ++i) {
            vec2 axes = wheel * (i == 0 ? vec2(2.1, .72) : vec2(1.59, .93));
            vec2 offset = ellipse / axes;
            float orbit = line((length(offset) - 1.) * axes.x, .6);
            float phase = i == 0 ? t * .105 + .32 : 3.14 - t * .145;
            float dotDist = length(ellipse - vec2(cos(phase), sin(phase)) * axes);
            float point = line(dotDist, 1.8) + .42 * exp(-.3 * dotDist);
            bg += cyan * (.19 * orbit + point) * power * smoothstep(wheel, 1.3 * wheel, r);
            ellipse = mat2(.813, .582, -.582, .813) * ellipse;
        }
    }
    float bearing = atan(p.y, p.x) / TAU;
    float dial = r - wheel;
    float minor = abs(fract(bearing * 120. + .5) - .5) * wheel * TAU / 120.;
    float major = abs(fract(bearing * 24. + .5) - .5) * wheel * TAU / 24.;
    float tick = line(minor, .48) * line(dial - wheel * .049, wheel * .008);
    tick += line(major, .67) * line(dial - wheel * .053, wheel * .018);
    float reticle = line(dial - wheel * .028, .52) + tick;
    reticle += line(dial - wheel * .093, .5) * (.28 + .6 * pow(abs(cos(bearing * TAU * 3.)), 8.));
    bg += cyan * power * (.46 * reticle + .14 * exp(-abs(dial) / 5.));

    if (r < hub) {
        float h = r / hub;
        float rim = line(r - .93 * hub, .72) + .34 * line(r - .88 * hub, .45);
        bg = navy * (.43 + h * h * .53) + cyan * (.55 * rim + .12 * pow(h, 6.)) * power;
        alpha = .95;
        // A crescent crossed by an inclined orbit. The far arc hides behind the planet.
        vec2 q = p / hub - vec2(0., .235);
        float planet = length(q);
        vec2 a = mat2(.925, -.38, .38, .925) * q;
        float orbit = abs(length(a * vec2(1., 3.8)) - .49);
        float ring = line(orbit * hub, 1.55) * step(0., max(planet - .257, -a.y));
        float disk = line(planet * hub, .255 * hub);
        float shade = length(q + vec2(.038, -.032));
        float crescent = disk * smoothstep(.22, .28, shade);
        bg += cyan * (.75 * ring + .75 * crescent + .6 * line((planet - .255) * hub, .7)
                 + .25 * exp(-abs(planet - .255) * 17.)) * (.45 + power * .7);
    }
    fragColor = vec4(bg, alpha * color.a);
}
]]

local glass = shared .. [[
void main() {
    vec2 p = (texCoord * vec2(textureSize(InSampler, 0)) - rect.xy - rect.zw * .5) * vec2(1., -1.);
    float r = length(p);
    float inner = shape.x, outer = rect.z * .5;
    if (r < inner - 5. || r > outer + 6.) discard;
    float angle = mod(atan(p.y, p.x) - params.x, TAU);
    float index = floor(angle / params.y);
    float count = mod(params.w, 16.);
    if (index >= count) discard;
    bool hover = index + 1. == mod(floor(params.w / 16.), 16.);
    bool selected = index + 1. == floor(params.w / 256.);
    float light = hover ? 1. : selected ? .58 : 0.;
    float u = fract(angle / params.y) - .5;
    float v = (r - inner) / (outer - inner);
    float arc = (abs(u) * params.y - .5 * (params.y - params.z)) * r;
    float corner = min(7., .065 * (outer - inner));
    vec2 d = vec2(arc, max(inner - r, r - outer)) + corner;
    float edge = min(max(d.x, d.y), 0.) + length(max(d, 0.)) - corner;
    float fill = 1. - smoothstep(-.75, .75, edge);
    vec3 navy = palette(color.x), cyan = palette(color.y);
    float power = color.z;
    float enamel = .73 + .59 * v + .11 * cos(9. * v + 1.5 * u);
    float bloom = exp(-abs(edge) * .19);
    float lip = line(edge + .95, .65);
    float bezel = line(outer - r - 4.5, 1.0) * (1. - smoothstep(.27, .46, abs(u)));
    float gleam = pow(max(0., 1. - abs(u * 2.)), 2.) * v * v;
    vec3 body = navy * enamel + cyan * (.018 + light * (.20 + .16 * v));
    body += cyan * power * ((.25 + .22 * v + light * .55) * lip + (.08 + .26 * light) * bloom
          + (.065 + light * .18) * gleam + bezel * (.16 + .8 * light));
    vec3 tint = mix(cyan, body, fill);
    float alpha = mix((.09 + light * .38) * power * bloom * (1. - smoothstep(2., 5., edge)), .94, fill);
    fragColor = vec4(tint, alpha * color.a);
}
]]

local white = {230, 250, 255}
local pale = {183, 218, 241}

local function dot(x, y, radius, c, alpha)
    dl.renderFilledCircle(x, y, radius, c[1], c[2], c[3], alpha, 0)
end

local function stroke(x1, y1, x2, y2, c, alpha, width)
    dl.renderLine(x1, y1, x2, y2, c[1], c[2], c[3], alpha, width)
end

local function outline(x, y, radius, c, alpha, width)
    dl.renderCircle(x, y, radius, c[1], c[2], c[3], alpha, 0, width)
end

-- Paths use a 24-unit square centered at the origin. Triples are circles.
local icons = {
    star = {{0,-11, 3,-3, 11,0, 3,3, 0,11, -3,3, -11,0, -3,-3, 0,-11}, {8,-10, 8,-6}, {6,-8, 10,-8}},
    wave = {{-11,0, -8,0, -5,-7, -1,9, 3,-10, 6,3, 8,0, 11,0}},
    pin = {{0,10, -6,2, -7,-3, -5,-8, 0,-10, 5,-8, 7,-3, 6,2, 0,10}, {0,-3,2.4}},
    compass = {{0,0,10}, {5,-5, 2,2, -5,5, -2,-2, 5,-5}, {-2,-2, 2,2}},
    resize = {{-9,-3, -9,-9, -3,-9}, {3,9, 9,9, 9,3}, {-9,-9, -3,-3}, {3,3, 9,9}, {3,-9, 9,-9, 9,-3}, {-9,3, -9,9, -3,9}},
    sun = {{0,0,5}, {0,-11, 0,-8}, {0,8, 0,11}, {-11,0, -8,0}, {8,0, 11,0}, {-8,-8,-6,-6}, {8,8,6,6}, {8,-8,6,-6}, {-8,8,-6,6}},
    reset = {{-9,-7, -9,-2, -4,-2}, {-9,-2, -6,-7, 0,-9, 6,-7, 9,-2, 8,4, 4,8, -2,9, -8,5}},
    moon = {{-2,-10, -7,-7, -10,-1, -8,5, -3,9, 3,9, 8,5, 10,1, 5,2, 1,1, -2,-2, -3,-6, -2,-10}},
    palette = {{0,9, -6,8, -10,3, -10,-3, -6,-8, 0,-10, 6,-8, 10,-4, 10,1, 7,3, 2,3, 3,7, 0,9}, {-6,1,1}, {-3,-5,1}, {3,-5,1}, {6,-1,1}},
    eye = {{-11,0, -6,-5, 0,-7, 6,-5, 11,0, 6,5, 0,7, -6,5, -11,0}, {0,0,3.2}},
}

local function icon(item, x, y, size, c, alpha)
    if type(item.icon) == "function" and pcall(item.icon, x, y, size, c, item) then return end
    local s, pen = size / 24, max(1.3, size * .066)
    for _, path in ipairs(icons[item.icon] or icons.star) do
        if #path == 3 then
            outline(x + path[1]*s, y + path[2]*s, path[3]*s, c, alpha, pen)
        else
            local points = {}
            for i = 1, #path, 2 do
                points[#points+1] = {x=x + path[i]*s, y=y + path[i+1]*s}
            end
            dl.renderPolyline(points, c[1], c[2], c[3], alpha, 0, pen)
        end
    end
end

local function label(s, x, y, size, limit, c, alpha, effect)
    local minimum = limit >= 44 and 13 or 10
    size = max(minimum, floor(size + .5))
    local w, h = imgui.calcTextSize(s, false, -1, size)
    if w > limit then
        size = max(minimum, floor(size * limit / w))
        w, h = imgui.calcTextSize(s, false, -1, size)
        if w > limit then
            -- Avoid cutting a multi-byte code point when shortening a custom label.
            local short = ""
            for ch in s:gmatch("[^\128-\191][\128-\191]*") do
                if imgui.calcTextSize(short .. ch .. "..", false, -1, size) > limit then break end
                short = short .. ch
            end
            s = short .. ".."
            w, h = imgui.calcTextSize(s, false, -1, size)
        end
    end
    dl.renderText(floor(x - w/2 + .5), floor(y - h/2 + .5), s, c[1], c[2], c[3], alpha, effect, size)
end

local function backdrop(m, root, effects)
    local theme, cx, cy = m.theme, m.cx, m.cy
    local hub, radius = root.inner, root.outer
    local blue, cyan = theme.blue, theme.cyan
    if effects and dl.renderShader(sky, 0, 0, m.width, m.height, {
        under=true, margin=0,
        params={m.time, radius/m.height, hub/m.height, theme.stars and 1 or 0},
        color={rgb(blue), rgb(cyan), theme.intensity, m.progress}
    }) then return true end

    local a = 255 * m.progress
    dl.renderFilledRect(0, 0, m.width, m.height, blue[1]*.4, blue[2]*.4, blue[3]*.4, a*.77)
    if theme.stars then
        for i = 1, 125 do
            dot((i * .618 % 1) * m.width, (i*i * .393 % 1) * m.height,
                .7 + .4 * (i%3), pale, a * (.47 + .27 * sin(i + m.time)))
        end
    end
    outline(cx, cy, radius * 1.06, cyan, a*.6, 1)
    dot(cx, cy, hub, blue, a)
    outline(cx, cy, hub * .93, cyan, a*.68, 1)
    icon({icon="moon"}, cx, cy - hub*.23, hub*.51, cyan, a)
    return false
end

local function fallbackRing(m, ring, alpha)
    local steps = max(4, math.ceil(56 * ring.step / tau))
    local da = (ring.step - ring.gap)/steps
    for i = 1, #ring.items do
        local first = ring.start + (i-1)*ring.step - .5*(ring.step-ring.gap)
        local lit = ring.hovered == i or ring.active == i
        local c = lit and m.theme.cyan or m.theme.blue
        local function point(a, r) return m.cx + cos(a)*r, m.cy + sin(a)*r end
        local x1, y1 = point(first, ring.inner)
        local x2, y2 = point(first, ring.outer)
        for k = 1, steps do
            local x3, y3 = point(first + k*da, ring.outer)
            local x4, y4 = point(first + k*da, ring.inner)
            dl.renderFilledQuad(x1,y1,x2,y2,x3,y3,x4,y4, c[1],c[2],c[3], alpha * (lit and .35 or .94))
            stroke(x2,y2,x3,y3, m.theme.cyan, alpha*.7, lit and 3 or 1)
            x1,y1,x2,y2 = x4,y4,x3,y3
        end
    end
end

local function sector(m, ring, i, item, alpha, effects)
    local theta = ring.start + (i-1)*ring.step
    local dx, dy = cos(theta), sin(theta)
    local r = (ring.inner + ring.outer) * .5
    local cell = min(ring.outer - ring.inner, (ring.step - ring.gap)*r, 220)
    local x, y = m.cx + dx*r, m.cy + dy*r
    local cyan, lime = m.theme.cyan, m.theme.lime
    local lit = ring.hovered == i or ring.active == i
    if item.disabled then alpha = alpha * .38 end
    local s = max(10, cell * .21)
    local iy = y - max(6, cell*.10)
    icon(item, x, iy, s, lit and white or cyan, alpha)
    if type(item.value) == "boolean" then
        local bx, by = x + .71*s, iy - .31*s
        if item.value then
            dot(bx, by, .19*s, lime, alpha*.16)
            dot(bx, by, max(2, .085*s), lime, alpha)
        else
            outline(bx, by, max(2, .085*s), pale, alpha*.75, 1)
        end
    end
    local effect = effects and (m.theme.sliceEffect or text.glint)(m.time + i*.21, lit and lime or cyan) or nil
    local baseline = y + max(7, cell*.116)
    label(item.label, x, baseline, max(14, cell*.145), cell*.81, white, alpha, effect)
    if type(item.value) == "string" and cell >= 72 then
        label(item.value, x, baseline + max(14, cell*.158), cell*.108, cell*.7, lit and lime or cyan, alpha)
    end
    if item.children then
        local position = ring.outer - (cell < 60 and 3 or max(8, cell*.085))
        local ax, ay = m.cx + dx*position, m.cy + dy*position
        local length = max(2.6, cell*.035)
        for side = -1, 1, 2 do
            stroke(ax, ay, ax - length*(.6*dx + side*dy), ay - length*(.6*dy - side*dx),
                ring.active == i and lime or cyan, alpha, max(1.2, cell*.011))
        end
    end
end

local function drawRing(m, ring, effects)
    local theme, r = m.theme, ring.outer
    local opacity = m.progress * ring.progress
    local state = #ring.items + 16*(ring.hovered or 0) + 256*(ring.active or 0)
    if not effects or not dl.renderShader(glass, m.cx-r, m.cy-r, 2*r, 2*r, {
        under=true, radius=ring.inner, margin=7,
        params={ring.start - ring.step*.5, ring.step, ring.gap, state},
        color={rgb(theme.blue), rgb(theme.cyan), theme.intensity, opacity}
    }) then
        fallbackRing(m, ring, opacity * 255)
    end
    for i, item in ipairs(ring.items) do
        sector(m, ring, i, item, opacity * 255, effects)
    end
end

--- Draw an Orbit wheel inside the active ImGui render callback.
--- @param model table Layout, selection and theme supplied by Orbit.
--- @return nil
function view.draw(model)
    local m, root = model, model.rings[1]
    local effects = backdrop(m, root, m.theme.shaders and dl.renderShader)
    for _, ring in ipairs(m.rings) do drawRing(m, ring, effects) end

    local x, y, h = m.cx, m.cy, root.inner
    local a, cyan = 255*m.progress, m.theme.cyan
    if m.hub then outline(x, y, .93*h, cyan, a*.8, 1.5) end
    local t = m.time*.52
    local u, v = .49*cos(t)*h, .129*sin(t)*h
    dot(x + .925*u - .38*v, y - .235*h - .38*u - .925*v, max(1.8, h*.034), m.theme.lime, a)
    local title = m.hovered and m.hovered.label or m.title
    local hint = #m.rings > 1 and "BACK" or "CLOSE"
    if m.hovered then
        local value = m.hovered.value
        if m.hovered.disabled then hint = "LOCKED"
        elseif type(value) == "boolean" then hint = value and "ON" or "OFF"
        elseif value ~= nil then hint = tostring(value)
        elseif m.hovered.children then hint = "EXPAND"
        else hint = "SELECT" end
    end
    local effect = effects and (m.theme.titleEffect or text.aurora)(m.time, cyan) or nil
    label(title, x, y+h*.25, h*.29, h*1.52, white, a, effect)
    label(hint, x, y+h*.56, h*.185, h*1.25, cyan, a)
    local edge = m.rings[#m.rings].outer
    local size = max(13, min(20, m.height*.021))
    if m.note and m.note ~= "" then
        label(m.note, x, (y-edge)*.48, size*1.18, m.width*.8, m.theme.lime, a)
    end
    local footer = m.height - min(m.height*.065, (y-edge)*.45)
    local pitch = min(size*9.7, m.width*.31)
    for i, guide in ipairs({"LMB  Select", "RMB  Expand", "ESC  Close"}) do
        local center = x + (i-2)*pitch
        label(guide, center, footer, size, pitch*.89, pale, a)
        if i < 3 then dot(center + pitch*.5, footer, 1.65, cyan, a*.87) end
    end
end

return view
