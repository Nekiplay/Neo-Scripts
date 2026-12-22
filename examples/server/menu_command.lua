-- Load with /slua load menu_command. Try /mymenu or /mymenu name.
local server = require("server")
local windows = setmetatable({}, { __mode = "k" })

local function run(name, args, sender, ctx)
    if not ctx.player then
        ctx.reply("Only players can open this menu.")
        return false
    end

    local page = args[1] or "home"
    if #args > 1 or (page ~= "home" and page ~= "name") then
        ctx.reply("Usage: /" .. name .. " [home|name]")
        return false
    end

    local menu = server.openContainer(ctx.player, "chest", "Welcome, " .. sender, 1)
    if not menu then return false end
    windows[menu] = true
    menu:setItem(4, {
        id = "minecraft:name_tag",
        name = page == "name" and sender or "Hello, " .. sender,
        lore = { "Click to close" }
    })
end

local function suggest(info)
    if info.argIndex == 1 then
        return { "home", { text = "name", tooltip = "Show your player name" } }
    end
    return {}
end

assert(registerCommand("mymenu", run, suggest), "Could not register /mymenu")

onSlotClick(function(event)
    if not event.container or not windows[event.container] then return end
    if event.slot == 4 and event.action == "PICKUP" then
        event.container:close()
    end
    return false
end)
