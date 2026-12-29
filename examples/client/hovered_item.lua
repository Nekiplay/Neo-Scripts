-- Load this client script in a world. Open a chest, pick up one stack
-- and hover over another. The script prints the identifier of the stack
-- in the slot whenever it changes. Empty slots clear the selection.
local player = require("player")
local previous

registerClientTick(function()
    local item = player.inventory.hoveredItem
    local id = item and item.identifier
    if id ~= previous then
        previous = id
        if id then print(id) end
    end
end)
