-- Load this client script in a world and change the first hotbar slot (index 0).
-- Both stone and diamond rotate as 3D models. No item renderer is used.
-- Clearing the slot hides the preview.
local player = require("player")
local stack, parts, label
local refresh = 0

registerClientTick(function()
    local current = player.inventory.getStack(0)
    if not current then
        stack, parts, refresh = nil, nil, 0
        return
    end

    -- Recheck in-place component changes and pack reloads without parsing JSON every frame.
    if current ~= stack or refresh == 0 then
        parts = current.models
        local first = parts and parts[1]
        label = first and first.id or current.identifier
        refresh = 5
    end
    stack = current
    refresh = refresh - 1
end)

register2DRenderer(function(ctx)
    if not stack then return end
    ctx.renderText(8, 8, label, 255, 255, 255, 255, true, 1)
    if not parts then return end
    local yaw = (os.clock() * 45) % 360
    for _, model in ipairs(parts) do
        ctx.renderModel(50, 64, model, nil, 44, yaw, 25, 0)
    end
end)
