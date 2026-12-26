-- Объёмный алмаз в руках и на земле. В инвентаре остаётся обычная иконка.
local textures = require("textures")

-- Половина толщины в пикселях модели. Цвет берётся из исходной текстуры.
local function diamondDepth(x, y, r, g, b, a)
    if a < 128 then return 0 end
    local dx, dy = math.abs(x - 7.5), math.abs(y - 8.5)
    local radius = math.max(dx, dy, (dx + dy) * 0.72)
    return math.max(0.75, 4 - math.floor(radius * 0.8) * 0.65)
end

textures.relief("item", "minecraft:diamond", diamondDepth)
