-- Load this client script in a world. Put an item in the first hotbar slot.
-- The HUD shows its GUI texture and the block texture under your feet, with pack IDs.
-- Change the item, walk onto a modded block or reload a resource pack to compare.
local player = require("player")
local world = require("world")
local itemLine, blockLine

local function describe(label, value)
    local file = value and value.getTexture()
    if not file then return label .. "  —" end
    return label .. "  " .. file .. "  [" .. value.texture_pack .. "]"
end

registerClientTick(function()
    local pos = player.getPos()
    if not pos then return end
    local block = world.getBlockState(math.floor(pos.x), math.floor(pos.y - 0.01), math.floor(pos.z))
    itemLine = describe("Item", player.inventory.getStack(0))
    blockLine = describe("Block", block)
end)

register2DRenderer(function(ctx)
    if not itemLine then return end
    ctx.renderText(8, 8, itemLine, 255, 255, 255, 255, true, 1)
    ctx.renderText(8, 21, blockLine, 255, 255, 255, 255, true, 1)
end)
