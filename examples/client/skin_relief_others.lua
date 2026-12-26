-- Объёмный второй слой скина у других игроков, видимый только на этом клиенте.
local textures = require("textures")
local world = require("world")
local player = require("player")

local function opaque(skin, x, y)
    local _, _, _, alpha = skin:getPixel(x, y)
    return (alpha or 0) >= 128
end

local function depth(x, y, r, g, b, a, skin)
    if a < 128 then return 0 end
    local edge = not opaque(skin, x - 1, y) or not opaque(skin, x + 1, y)
              or not opaque(skin, x, y - 1) or not opaque(skin, x, y + 1)
    return (edge and 0.55 or 0.85) + 0.15 * (r + g + b) / 765
end

-- Раз в секунду проверяем новых игроков и догрузившиеся скины.
-- Готовый рельеф для того же игрока и текстуры мод берёт из кеша.
local waitTicks = 0
registerClientTick(function()
    local me = player.entity
    if not me then
        waitTicks = 0
        return
    end
    if waitTicks > 0 then
        waitTicks = waitTicks - 1
        return
    end
    waitTicks = 19

    for _, entity in ipairs(world.getEntities()) do
        if entity.identifier == "minecraft:player" and entity.uuid ~= me.uuid then
            textures.skinRelief(entity, depth)
        end
    end
end)
