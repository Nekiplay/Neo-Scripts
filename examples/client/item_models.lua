-- Put a stone block in hotbar slot 1 and load this client script in a world.
-- The HUD shows minecraft:block/stone and a rotating preview of its inherited cube.
-- Reload the script after changing the item or resource packs.
local player = require("player")
local parts

registerClientTick(function()
    if parts then return end
    local stack = player.inventory.getStack(0)
    if stack then parts = stack.models or {} end
end)

register2DRenderer(function(ctx)
    if not parts then return end
    local first = parts[1]
    ctx.renderText(8, 8, first and first.id or "No JSON model", 255, 255, 255, 255, true, 1)
    local yaw = (os.clock() * 45) % 360
    for _, model in ipairs(parts) do
        if model.elements then
            ctx.renderModel(50, 64, model, nil, 44, yaw, 25, 0)
        end
    end
end)
