-- Load as a client script in a world. Walk a few blocks and look back
-- or switch to third person. The HUD line and your trail have a white-hot cyan core and drifting blue mist.
local player = require("player")
local points = {}

local function playerMove(event)
    if not event.has_position then return true end
    local last = points[#points]
    local x, y, z = event.x, event.y + 0.06, event.z
    if last then
        local d2 = (x-last.x)^2 + (y-last.y)^2 + (z-last.z)^2
        if d2 < 0.0025 then return true end
        if d2 > 64 then points = {} end -- Don't connect teleports.
    end
    points[#points+1] = {x=x, y=y, z=z}
    if #points > 80 then table.remove(points, 1) end
    return true
end

registerPlayerSendMovementEvent(playerMove)
registerLevelChangeEvent(function() points = {} end)

-- Keep the epoch out of GLSL floats to preserve sub-second precision.
local phase = os.time() % 256
local glow = {
    condition = function(method)
        return method == "renderLine" or method == "renderPolyline"
    end,
    color = {0.02, 0.85, 1, 1},
    params = {0, 0.55, 0, 0}, -- animation time, mist strength
    margin = 18,
    -- Store narrow and wide horizontal glow separately.
    prepass = [[
#version 330
uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
in vec2 texCoord;
out vec4 fragColor;
void main() {
    vec2 dx = vec2(1.0 / float(textureSize(InSampler, 0).x), 0.0);
    vec2 light = vec2(0.0);
    for (int i = -14; i <= 14; ++i) {
        vec2 uv = texCoord + float(i) * dx;
        float a = texture(InSampler, uv).a;
        if (a > 0.0) {
            float depth = texture(DepthSampler, uv).r;
            float fade = mix(0.6, 1.0, smoothstep(0.0, 0.015, depth));
            light = max(light, a * fade * exp2(-float(i*i) * vec2(0.15, 0.026)));
        }
    }
    fragColor = vec4(light, 0.0, light.y);
}
]],
    source = [[
#version 330
uniform sampler2D InSampler;
uniform sampler2D SceneSampler;
layout(std140) uniform Shader2D {
    vec4 rect;
    vec4 params;
    vec4 color;
    vec4 shape;
};
in vec2 texCoord;
out vec4 fragColor;

float hash(vec2 p) {
    vec3 q = fract(p.xyx * vec3(0.1031, 0.1030, 0.0973));
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float mist(vec2 p) {
    vec2 cell = floor(p);
    vec2 f = smoothstep(vec2(0.0), vec2(1.0), fract(p));
    return mix(mix(hash(cell), hash(cell + vec2(1,0)), f.x),
               mix(hash(cell + vec2(0,1)), hash(cell + vec2(1,1)), f.x), f.y);
}

void main() {
    vec2 dy = vec2(0.0, 1.0 / float(textureSize(InSampler, 0).y));
    vec2 light = vec2(0.0);
    for (int i = -14; i <= 14; ++i) {
        vec2 tap = texture(InSampler, texCoord + float(i) * dy).rg;
        light = max(light, tap * exp2(-float(i*i) * vec2(0.15, 0.026)));
    }
    if (light.y <= 0.0) discard;

    float core = texture(SceneSampler, texCoord).a;
    vec2 p = gl_FragCoord.xy / 24.0 - vec2(0.22, 0.7) * params.x;
    float curl = mist(p + vec2(0.0, 0.35 * params.x));
    float haze = mist(p * 2.2 + vec2(2.5 * curl, -curl));
    float smoke = light.y * params.y * (0.25 + 1.15 * haze);
    vec3 halo = mix(vec3(0.08, 0.24, 1.0), color.rgb, 0.4 * curl + 0.6 * light.x);
    vec3 neon = mix(halo, vec3(0.82, 1.0, 1.0), core);
    fragColor = vec4(neon, color.a * min(1.0, core + 0.86 * light.x + smoke));
}
]]
}

register2DRenderer(function(ctx)
    glow.params[1] = phase + os.clock()
    ctx.renderLine(12, 14, 64, 14, 255, 255, 255, 255, 2, glow)
end)

registerWorldRenderer(function(ctx)
    if #points < 2 or not player.getPos() then return end
    glow.params[1] = phase + os.clock()
    ctx.renderPolyline(points, 255, 255, 255, 255, 4, false, false, glow)
end)
