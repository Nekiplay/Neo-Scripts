-- Цвет контура мобов по здоровью. 5 HP соответствуют 2,5 сердцам.
local function healthColor(mob)
    local hp = mob.health
    if hp < 5 then return 0xFF3030 end
    if hp <= mob.max_health * 0.5 then return 0xFFD52A end
    return 0x38EB65
end

-- Берём цвет ближайшего пикселя модели, чтобы на границе не смешивать цвета мобов.
local fragment = [[#version 330
uniform sampler2D InSampler;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 pixel = 1.0 / vec2(textureSize(InSampler, 0));
    float center = texture(InSampler, texCoord).a;
    vec3 color = vec3(0.0);
    float nearest = 3.0;
    for (int y = -2; y <= 2; ++y) {
        for (int x = -2; x <= 2; ++x) {
            vec2 offset = vec2(x, y);
            float d = length(offset);
            if (d >= nearest) continue;
            vec4 neighbor = texture(InSampler, texCoord + offset * pixel);
            if (neighbor.a > 0.0) {
                nearest = d;
                color = neighbor.rgb;
            }
        }
    }
    float edge = (1.0 - center) * (1.0 - smoothstep(1.5, 2.5, nearest));
    fragColor = vec4(color, edge);
}
]]

registerWorldRenderer(function(ctx)
    local ok, err = ctx.renderShader("mob_outline", fragment, healthColor)
    if not ok then error(err) end
end)
