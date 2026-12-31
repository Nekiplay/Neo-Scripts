-- Load this copy in place of hologram.lua to spin the item at the altar.
local x, y, z = 0.5, 65, 0.5
registerWorldRenderer(function(r)
    r.renderItemStack(x, y, z, "minecraft:diamond", 1, 84, 0.06)
    r.renderText(x, y + 0.8, z, "Diamond", 1, 90, 230, 255, false)
end)
