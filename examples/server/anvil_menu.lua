-- Server script for Neo Scripts 26.2. Right-click the air with a name tag.
local server = require("server")
local prompts = setmetatable({}, { __mode = "k" })

registerUseItemCallback(function(event)
    if event.hand ~= "MAIN_HAND" or not event.item then return end
    if event.item.identifier == "minecraft:name_tag" then
        local menu = server.openContainer(event.player, {
            type = "anvil", title = "Enter a label", mode = "input", text = ""
        })
        if menu then prompts[menu] = true end
        return false
    elseif event.item.identifier == "minecraft:anvil" then
        server.openContainer(event.player, {
            type = "anvil", title = "Portable anvil", mode = "vanilla"
        })
        return false
    end
end)

registerAnvilRename(function(event)
    if not event.container or not prompts[event.container] then return end
    -- This runs on edits, possibly many times. Do not issue rewards here.
    if event.name:find("[<>]") then return false end
end)

registerAnvilResult(function(event)
    local menu = event.container
    if not menu or not prompts[menu] then return end
    if event.action ~= "PICKUP" or event.button ~= 0 then return false end

    local label = event.name:match("^%s*(.-)%s*$")
    if label == "" or label:find("[<>]") then return false end
    prompts[menu] = nil
    menu:close()
    local preview = server.openContainer(event.player, "hopper", "Your label")
    if preview then
        preview:setItem(2, {id = "minecraft:paper", name = label, glow = true})
    end
    return false
end)

-- This rule applies to all anvils, including blocks placed in the world.
registerAnvilEnchant(function(event)
    if event.changes["minecraft:mending"] then
        return false
    end
end)
