-- Load this client script in a world and move the pointer across a chest.
-- Each newly hovered slot prints its menu index and item identifier or "empty".
local player = require("player")
local previous

registerClientTick(function()
    local slot = player.inventory.hoveredSlot
    if slot == previous then return end
    previous = slot
    if slot == nil then return end

    local item = player.inventory.hoveredItem
    print(("Slot %d - %s"):format(slot, item and item.identifier or "empty"))
end)
