-- Copy server-modules/logo.png and server-modules/common/cfg.lua into
-- config/neoscripts/server-modules/ with the same relative paths.
-- Run this server script instead of common_items.lua (both define minigame:token).
local server = require("server")
local pending = {}
local scripts = {
    { file = "common/items.lua", common = true, lines = [[
        local content = require("content")
        local cfg = require("cfg")
        assert(content.registerItem("minigame:token", content.createSettings(cfg)))
        assert(content.registerItem("minigame:ruby", {
            name = "Test Ruby", model = "minecraft:emerald"
        }))
    ]] },
    { file = "verify.lua", lines = [[
        local player = require("player")
        local last = ""
        registerClientTick(function()
            local me = player.entity
            local stack = me and me.mainHand
            if stack and stack.identifier ~= last then
                last = stack.identifier
                print("RUNTIME_CLIENT", last, stack.count, stack.item_model)
            end
        end)
    ]] }
}

onPlayerJoin(function(e)
    local id = server.requestClientScripts(e.player, "RuntimeCheck", scripts, {"logo.png", "common/cfg.lua"})
    if id then pending[id] = true end
end)

onClientScriptStatus(function(e)
    if not pending[e.id] then return end
    pending[e.id] = nil
    if e.status ~= "accepted" then return end
    server.executeCommand("give " .. e.player.name .. " minigame:token 2")
    e.player.giveItem("minigame:ruby", 1)
end)
