-- hand_items_outline.lua
-- Жирная обводка предмета в руке (target held_outline), оптимизированная

-- ===== НАСТРОЙКА ШИРИНЫ ОБВОДКИ =====
local outlineWidth = 6   -- пикселей при толщине 1.0; можно 8–10
-- =====================================

local rarityColors = {
    COMMON    = 0xFFFFFF,
    UNCOMMON  = 0x40D940,
    RARE      = 0x4090FF,
    EPIC      = 0xBF40FF,
    LEGENDARY = 0xFFA600,
    SPECIAL   = 0xff3b3b,
}
local defaultColor = 0x40D9FF

local function stripColors(s) return (s:gsub("§.", "")) end

local function getRarityColor(item)
    if not item or not item.lore then return defaultColor end
    for i = #item.lore, 1, -1 do
        local text = stripColors(item.lore[i]):upper()
        for rarity, color in pairs(rarityColors) do
            if text:find(rarity, 1, true) then return color end
        end
    end
    return defaultColor
end

local function selectAnyItem(stack, hand)
    if not stack then return nil end
    return getRarityColor(stack), 1.0
end

-- Два прохода по осям. Красный канал хранит 128 + dx, ноль означает пустую строку.
assert(outlineWidth > 0 and outlineWidth <= 127, "outlineWidth must be in (0, 127]")
local header = string.format([[#version 330
#define LIMIT %d
#define WIDTH %s
uniform sampler2D InSampler;
in vec2 texCoord;
out vec4 fragColor;
]], math.ceil(outlineWidth), (string.format("%.6f", outlineWidth):gsub(",", ".")))

local horizontal = header .. [[
void main() {
    ivec2 size = textureSize(InSampler, 0);
    ivec2 p = ivec2(texCoord * vec2(size));
    int code = 0;
    if (texelFetch(InSampler, p, 0).a > 0.0) {
        code = 128;
    } else {
        for (int d = 1; d <= LIMIT; ++d) {
            if (p.x >= d && texelFetch(InSampler, p - ivec2(d, 0), 0).a > 0.0) {
                code = 128 - d;
                break;
            }
            if (p.x + d < size.x && texelFetch(InSampler, p + ivec2(d, 0), 0).a > 0.0) {
                code = 128 + d;
                break;
            }
        }
    }
    fragColor = vec4(float(code) / 255.0, 0.0, 0.0, 1.0);
}
]]

-- Выбираем минимальное dx² + dy². Цвет и толщину берём из исходной маски.
local vertical = header .. [[
uniform sampler2D SceneSampler;

void main() {
    ivec2 size = textureSize(InSampler, 0);
    ivec2 p = ivec2(texCoord * vec2(size));
    fragColor = vec4(0.0);
    int best = (LIMIT + 1) * (LIMIT + 1);
    ivec2 nearest = p;
    for (int dy = max(-LIMIT, -p.y); dy <= min(LIMIT, size.y - 1 - p.y); ++dy) {
        int code = int(texelFetch(InSampler, p + ivec2(0, dy), 0).r * 255.0 + 0.5);
        if (code == 0) continue;
        int dx = code - 128;
        int d2 = dx * dx + dy * dy;
        if (d2 == 0) return;
        if (d2 < best) {
            best = d2;
            nearest = p + ivec2(dx, dy);
        }
    }
    if (float(best) >= (WIDTH + 1.0) * (WIDTH + 1.0)) return;
    vec4 marker = texelFetch(SceneSampler, nearest, 0);
    float radius = WIDTH * marker.a;
    float edge = 1.0 - smoothstep(radius, radius + 1.0, sqrt(float(best)));
    fragColor = vec4(marker.rgb, edge);
}
]]

registerWorldRenderer(function(ctx)
    local ok, err = ctx.renderShader("held_outline", {
        prepass = horizontal,
        source = vertical,
        select = selectAnyItem,
    })
    if not ok then error(err) end
end)

