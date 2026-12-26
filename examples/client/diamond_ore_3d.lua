-- Рельеф вкраплений на всех гранях обычной и глубинной алмазной руды.
local textures = require("textures")
local heightScale = 1.0

local function crystalHeight(x, y, r, g, b, a)
    -- Бирюзовые пиксели отличаются от серого камня избытком зелёного и синего.
    if a < 128 or math.min(g, b) - r < 14 then return 0 end
    -- Светлые участки выступают сильнее тёмных краёв.
    local brightness = (g + b) / 2
    if brightness >= 200 then return 1.25 * heightScale end
    if brightness >= 130 then return 0.85 * heightScale end
    return 0.45 * heightScale
end

textures.relief("block", "minecraft:diamond_ore", crystalHeight)
textures.relief("block", "minecraft:deepslate_diamond_ore", crystalHeight)
