-- Сервер. Скопируйте twilight.fsh и aurora.gif в config/neoscripts/server-modules/.
local server = require("server")
local pending = {}
local client = [=[
local player = require("player")
local function crouching()
    return player.isSneaking()
end

registerWorldRenderer(function(ctx)
    assert(ctx.renderShader("sky", {source = "aurora.gif", layout = "repeat"}))
    assert(ctx.renderShader("world", {source = "twilight.fsh", condition = crouching}))
end)
]=]

onClientScriptStatus(function(event)
    if not pending[event.id] then return end
    print(pending[event.id], event.status)
    pending[event.id] = nil
end)

onPlayerJoin(function(event)
    local id = server.requestClientScript(event.player, "twilight", client, {
        "twilight.fsh", "aurora.gif"
    })
    if id then pending[id] = event.name else print("Client request busy", event.name) end
end)
