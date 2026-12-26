-- Server script. Clients need a version with common item support.
local server = require("server")
local pending = {}

local scripts = {
    {
        file = "common/items.lua",
        common = true,
        lines = [[
            local content = require("content")
            local settings = content.createSettings({
                name = "Minigame Token",
                maxStackSize = 16,
                model = "minecraft:emerald"
            })
            assert(content.registerItem("minigame:token", settings))
        ]]
    }
}

onPlayerJoin(function(event)
    local id = server.requestClientScripts(event.player, "minigame", scripts)
    if id then pending[id] = true end
end)

onClientScriptStatus(function(event)
    if not pending[event.id] then return end
    pending[event.id] = nil
    if event.status == "accepted" then
        event.player.giveItem("minigame:token", 2)
        -- Operators can also use /give @s minigame:token 2
    end
end)
