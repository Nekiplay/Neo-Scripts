-- Load as a client script in a world. Walk a few blocks and look back
-- or switch to third person. The HUD line and your trail glow cyan.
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

-- The first pass expands horizontally using the original mask depth.
-- The second expands vertically and removes the original line.
local glow = {
    condition = function(method)
        return method == "renderLine" or method == "renderPolyline"
    end,
    color = {0.1, 0.9, 1, 1},
    margin = 4,
    prepass = [[
#version 330
uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
in vec2 texCoord;
out vec4 fragColor;
void main() {
    vec2 dx = vec2(1.0 / float(textureSize(InSampler, 0).x), 0.0);
    float coverage = 0.0;
    for (int i = -2; i <= 2; ++i) {
        vec2 uv = texCoord + float(i) * dx;
        float a = texture(InSampler, uv).a;
        if (a > 0.0) {
            float depth = texture(DepthSampler, uv).r;
            coverage = max(coverage, a * mix(0.45, 1.0, smoothstep(0.0, 0.015, depth)));
        }
    }
    fragColor = vec4(coverage);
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
void main() {
    vec2 dy = vec2(0.0, 1.0 / float(textureSize(InSampler, 0).y));
    float outer = 0.0;
    for (int i = -2; i <= 2; ++i) {
        outer = max(outer, texture(InSampler, texCoord + float(i) * dy).a);
    }
    float center = texture(SceneSampler, texCoord).a;
    fragColor = vec4(color.rgb, color.a * outer * (1.0 - center));
}
]]
}

register2DRenderer(function(ctx)
    ctx.renderLine(12, 14, 64, 14, 255, 255, 255, 255, 2, glow)
end)

registerWorldRenderer(function(ctx)
    if #points < 2 or not player.getPos() then return end
    ctx.renderPolyline(points, 255, 255, 255, 255, 4, false, false, glow)
end)
