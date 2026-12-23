-- Replace this URL with a direct link to your resource pack ZIP.
local server = require("server")
local url = "https://example.com/arena.zip"
local packs = {}

onResourcePackStatus(function(event)
    local key = event.player.uuid
    if packs[key] ~= event.id then return end
    print("Arena pack", key, event.status)
    if event.terminal and event.status ~= "SUCCESSFULLY_LOADED" then
        packs[key] = nil
    end
end)

registerCommand("arenapack", function(name, args, sender, ctx)
    local player = ctx.player
    if not player then ctx.reply("Players only.") return false end
    local key = player.uuid
    if args[1] and args[1] ~= "remove" then
        ctx.reply("Usage: /arenapack [remove]")
        return false
    end

    if packs[key] then
        server.removeResourcePack(player, packs[key])
        packs[key] = nil
    end
    if args[1] == "remove" then return end

    packs[key] = server.sendResourcePack(player, url, {
        prompt = "Use the arena textures for this match?",
        required = false
    })
    if not packs[key] then
        ctx.reply("Could not send the resource pack.")
        return false
    end
    ctx.reply("Resource pack requested.")
end)
