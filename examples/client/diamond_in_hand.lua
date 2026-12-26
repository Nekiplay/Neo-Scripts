-- Контур алмаза от первого лица. Толщина указана в пикселях экрана.
local fragment = [[#version 330
uniform sampler2D InSampler;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 pixel = 1.0 / vec2(textureSize(InSampler, 0));
    float center = texture(InSampler, texCoord).a;
    float coverage = 0.0;
    const float radius = 2.5;
    for (int y = -3; y <= 3; ++y) {
        for (int x = -3; x <= 3; ++x) {
            vec2 offset = vec2(x, y);
            float weight = clamp(radius + 0.5 - length(offset), 0.0, 1.0);
            float alpha = texture(InSampler, texCoord + offset * pixel).a;
            coverage = max(coverage, alpha * weight);
        }
    }
    // Внутренность модели остаётся исходной.
    float edge = coverage * (1.0 - center);
    fragColor = vec4(0.25, 0.85, 1.0, edge);
}
]]

-- Включите для проверки фильтра и маски. Вместо контура появится сплошной силуэт.
local debugMask = false
if debugMask then
    fragment = [[#version 330
uniform sampler2D InSampler;
in vec2 texCoord;
out vec4 fragColor;
void main() {
    fragColor = vec4(0.25, 0.85, 1.0, texture(InSampler, texCoord).a);
}
]]
end

local lastSeen = {}
local function selectDiamond(stack, hand)
    -- Для одной руки добавьте проверку hand == "main" или hand == "off".
    local id = stack.identifier
    local selected = id == "minecraft:diamond" or stack.translation_id == "item.minecraft.diamond"
    if debugMask and lastSeen[hand] ~= id then
        lastSeen[hand] = id
        print("held_outline " .. hand .. " " .. tostring(id) .. " selected=" .. tostring(selected))
    end
    return selected
end

registerWorldRenderer(function(ctx)
    local ok, err = ctx.renderShader("held_outline", {source = fragment, select = selectDiamond})
    if not ok then error(err) end
end)
