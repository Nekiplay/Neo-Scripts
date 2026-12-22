-- Right-click the air with paper. Type a quantity on line 1.
local server = require("server")
local items = require("items")
local product = "minecraft:bread"
local currency = "minecraft:emerald"
local price = 1

registerUseItemCallback(function(event)
    if event.hand ~= "MAIN_HAND" or not event.item
        or event.item.identifier ~= "minecraft:paper" then return end

    server.openSign(event.player, {
        "",
        "Buy bread",
        "1 emerald each",
        "Enter 1-64"
    }, "bread_shop")
    return false
end)

registerSignUpdate(function(event)
    if event.tag ~= "bread_shop" then return end
    -- All four lines are editable. Only the quantity comes from the client.
    local digits = event.lines[1]:match("^%s*([1-9]%d?)%s*$")
    local amount = tonumber(digits)
    if not amount or amount > 64 then return end

    local inventory = event.player.inventory
    local cost = amount * price
    local balance, empty = 0, nil
    -- LuaInventory uses slots 1..36 for the hotbar and main storage.
    for slot = 1, 36 do
        local stack = inventory[slot]
        if not stack then
            empty = empty or slot
        elseif stack.identifier == currency then
            balance = balance + stack.count
        end
    end
    if not empty or balance < cost then return end

    local goods = items.getFromIdentifier(product)
    if not goods or amount > goods.max_count then return end
    goods.count = amount
    local paid = inventory.removeItem(currency, cost)
    if paid ~= cost or not inventory.setItem(empty, goods) then
        if paid and paid > 0 then
            inventory.giveItem(items.getFromIdentifier(currency), paid)
        end
    end
end)
