-- Server script for Neo Scripts 26.2. Use a compass in your main hand.
local server = require("server")

-- Each opening has a distinct key. Closed windows can be garbage-collected.
local pages = setmetatable({}, { __mode = "k" })
local catalog = {
    "apple", "bread", "carrot", "potato", "cookie", "melon_slice", "pumpkin_pie",
    "oak_log", "spruce_log", "birch_log", "jungle_log", "acacia_log", "cherry_log"
}
local pageSize = 7
local lastPage = math.ceil(#catalog / pageSize)

local function button(menu, slot, id, label, ...)
    menu:setItem(slot, {
        id = "minecraft:" .. id,
        name = label,
        lore = { ... },
        glow = true
    })
end

local function draw(menu, page)
    menu:clear()
    pages[menu] = page
    if page == 0 then
        button(menu, 11, "book", "Server info", "Left: player list", "Right: help")
        button(menu, 13, "chest", "Browse items", "Open the catalog")
        button(menu, 15, "paper", "Test withdrawal", "Creative players only")
        -- Opt this slot into transfers. The move handler still checks access.
        menu:setCanTake(15, true)
        button(menu, 22, "barrier", "Close")
        return
    end

    for offset = 0, pageSize - 1 do
        local id = catalog[(page - 1) * pageSize + offset + 1]
        if id then menu:setItem(10 + offset, "minecraft:" .. id) end
    end
    if page > 1 then button(menu, 18, "arrow", "Previous") end
    button(menu, 22, "compass", "Home", "Page " .. page .. " of " .. lastPage)
    if page < lastPage then button(menu, 26, "arrow", "Next") end
end

local function openFor(player)
    local menu = server.openContainer(player, {
        type = "chest", rows = 3, title = "Server menu"
    })
    if menu then draw(menu, 0) end
    return menu
end

registerUseItemCallback(function(event)
    if event.hand == "MAIN_HAND" and event.item
        and event.item.identifier == "minecraft:compass" then
        openFor(event.player)
        return false
    end
end)

registerSlotClick(function(event)
    local menu = event.container
    if not menu or pages[menu] == nil then return end
    local page, slot = pages[menu], event.slot
    if slot < 0 or slot >= menu.size then return end

    -- Route the test item to the move and drop events below.
    if page == 0 and slot == 15 then return end
    if event.action ~= "PICKUP" or event.carried then return false end

    if page == 0 then
        if slot == 11 then
            menu:close()
            server.executePlayerCommand(event.player, event.button == 1 and "help" or "list")
        elseif slot == 13 then
            draw(menu, 1)
        elseif slot == 22 then
            menu:close()
        end
    elseif slot == 18 and page > 1 then
        draw(menu, page - 1)
    elseif slot == 26 and page < lastPage then
        draw(menu, page + 1)
    elseif slot == 22 then
        draw(menu, 0)
    end
    return false
end)

registerItemMove(function(event)
    local menu = event.container
    if not menu or pages[menu] == nil then return end
    if pages[menu] == 0 and event.fromSlot == 15 then
        return string.upper(event.player.gamemode or "") == "CREATIVE" and event.action == "PICKUP"
    end
    if event.toSlot >= 0 and event.toSlot < menu.size then return false end
end)

registerItemDrop(function(event)
    local menu = event.container
    if menu and pages[menu] ~= nil and event.slot >= 0 and event.slot < menu.size then
        return false
    end
end)
