-- Replace this URL with a direct link to your resource pack ZIP.
local server = require("server")
local url = "https://example.com/arena.zip"
local requests = {}

onPlayerJoin(function(event)
    print(event.name .. " joined")
    requests[event.uuid] = server.sendResourcePack(event.player, url, {
        prompt = "Use the arena textures?",
        required = false
    })
end)

onResourcePackStatus(function(event)
    local key = event.player.uuid
    if requests[key] ~= event.id then return end
    if event.status == "SUCCESSFULLY_LOADED" then
        event.world.playSoundFor(event.player, "minecraft:entity.player.levelup", 60)
    end
    if event.terminal then requests[key] = nil end
end)

onPlayerLeave(function(event)
    requests[event.uuid] = nil
    print(event.name .. " left")
end)
