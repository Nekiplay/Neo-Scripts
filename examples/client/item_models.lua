-- Load this client script in a world and change the first hotbar slot (index 0).
-- Stone shows a rotating cube. A diamond uses Minecraft's item renderer.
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
        -- A generated sprite or special layer needs the native renderer for the full stack.
        for _, model in ipairs(parts or {}) do
            if not model.elements or #model.elements == 0 then
                parts = nil
                break
            end
        end
        refresh = 5
    end
    stack = current
    refresh = refresh - 1
end)

register2DRenderer(function(ctx)
    if not stack then return end
    ctx.renderText(8, 8, label, 255, 255, 255, 255, true, 1)
    if parts and parts[1] then
        local yaw = (os.clock() * 45) % 360
        for _, model in ipairs(parts) do
            if not ctx.renderModel(50, 64, model, nil, 44, yaw, 25, 0) then
                parts = nil
                break
            end
        end
        if parts then return end
    end
    ctx.renderItemStack(28, 42, stack, 2.75)
end)
