-- Цвет контура мобов по здоровью. 5 HP соответствуют 2,5 сердцам.
local function healthColor(mob)
    local hp = mob.health
    if hp < 5 then return 0xFF3030, 1.0 end
    if hp <= mob.max_health * 0.5 then return 0xFFD52A, 0.75 end
    return 0x38EB65, 0.45
end

-- Берём цвет ближайшего пикселя модели, чтобы на границе не смешивать цвета мобов.
local fragment = [[#version 330
uniform sampler2D InSampler;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 pixel = 1.0 / vec2(textureSize(InSampler, 0));
    vec4 centerSample = texture(InSampler, texCoord);
    float center = step(0.001, max(max(centerSample.r, centerSample.g), max(centerSample.b, centerSample.a)));
    vec3 color = vec3(0.0);
    float thickness = 0.0;
    float nearest = 3.0;
    for (int y = -3; y <= 3; ++y) {
        for (int x = -3; x <= 3; ++x) {
            vec2 offset = vec2(x, y);
            float d = length(offset);
            if (d >= nearest) continue;
            vec4 neighbor = texture(InSampler, texCoord + offset * pixel);
            if (max(max(neighbor.r, neighbor.g), max(neighbor.b, neighbor.a)) > 0.001) {
                nearest = d;
                color = neighbor.rgb;
                thickness = neighbor.a;
            }
        }
    }
    float radius = 1.0 + thickness * 2.0;
    float edge = (1.0 - center) * (1.0 - smoothstep(radius - 0.5, radius + 0.5, nearest));
    fragColor = vec4(color, edge);
}
]]

registerWorldRenderer(function(ctx)
    -- Условие ограничивает список, healthColor возвращает цвет и толщину контура.
    local function isDamaged(mob)
        return mob.health < mob.max_health * 0.75
    end

    local ok, err = ctx.renderShader("mob_outline", {source = fragment, select = healthColor, condition = isDamaged})
    if not ok then error(err) end
end)
