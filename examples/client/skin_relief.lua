-- Объёмный второй слой своего скина. Посмотрите на персонажа в режиме F5.
local textures = require("textures")

local function opaque(skin, x, y)
    local _, _, _, alpha = skin:getPixel(x, y)
    return (alpha or 0) >= 128
end

local function depth(x, y, r, g, b, a, skin)
    if a < 128 then return 0 end

    -- Слегка скругляем край и приподнимаем светлые детали.
    local edge = not opaque(skin, x - 1, y) or not opaque(skin, x + 1, y)
              or not opaque(skin, x, y - 1) or not opaque(skin, x, y + 1)
    local brightness = (r + g + b) / 765
    return (edge and 0.55 or 0.85) + brightness * 0.15
end

-- Повторяем после загрузки скина или смены мира. Готовая модель кешируется.
registerClientTick(function()
    textures.skinRelief("self", depth)
end)
