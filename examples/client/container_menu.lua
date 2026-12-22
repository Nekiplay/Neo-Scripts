local player = require("player")
local buttons, prompt

registerKeyEvent(function(key, action)
    if key ~= 297 or action ~= "Press" then return end -- F8
    buttons = player.openContainer("chest", "Quantity", 1)
    if not buttons then return end
    buttons:setItem(4, {
        id = "minecraft:paper", name = "Enter a quantity",
        lore = { "Choose a number from 1 to 64" }, glow = true
    })
    return false
end)

onSlotClick(function(e)
    if not buttons or e.container ~= buttons then return end
    if e.slot == 4 and e.action == "PICKUP" and e.button == 0 then
        prompt = player.openContainer({
            type = "anvil", title = "Enter 1 to 64", text = ""
        })
    end
    return false
end)

onAnvilRename(function(e)
    if prompt and e.container == prompt then
        return e.name:match("^%d%d?$") ~= nil or e.name == ""
    end
end)

onAnvilResult(function(e)
    if not prompt or e.container ~= prompt then return end
    local count = tonumber(e.name)
    if count and count >= 1 and count <= 64 then
        prompt:close()
        player.addMessage("Selected quantity: " .. count)
    else
        player.addMessage("Enter a number from 1 to 64.")
    end
    return false
end)
