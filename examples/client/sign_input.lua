-- Press F8, type a quantity on line 1 and click Done.
local player = require("player")
local pending

registerKeyEvent(function(key, action)
    if key ~= 297 or action ~= "Press" then return end
    local id = player.openSign({
        "",
        "Quantity",
        "Enter 1 to 64",
        "Click Done"
    }, "quantity")
    if id then
        pending = id
        return false
    end
end)

registerSignUpdate(function(event)
    if event.id ~= pending or event.tag ~= "quantity" then return end
    pending = nil
    local digits = event.lines[1]:match("^%s*([1-9]%d?)%s*$")
    local amount = tonumber(digits)
    if not amount or amount > 64 then
        player.addMessage("Enter a number from 1 to 64. Press F8 to retry.")
        return
    end
    player.addMessage("Selected quantity: " .. amount)
end)
