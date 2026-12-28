-- Copy server-modules/logo.png to config/neoscripts/server-modules/logo.png.
-- Keep each slot stable across restarts. Use one request per player for all scripts.
local server = require("server")
local pending = {}
local scripts = {
    { file = "common/blocks.lua", common = true, lines = [[
        local content = require("content")
        assert(content.registerBlock("minigame:logo", {
            slot = 7, name = "Logo Block", texture = "logo.png",
            hardness = 1.5, resistance = 6, sound = "stone", maxStackSize = 32
        }))
        assert(content.registerBlock("minigame:ice", content.blockSettings({
            slot = 8, name = "Slippery Block", model = "minecraft:block/diamond_block",
            hardness = 0.5, friction = 0.98, sound = "glass"
        })))
        assert(content.registerBlock("minigame:display", {
            slot = 10, facing = "player", model = "minecraft:block/furnace"
        }))
        assert(content.registerStairs("minigame:steps", {
            slot = 11, model = "minecraft:block/oak_stairs", sound = "wood"
        }))
    ]] }
}

onPlayerJoin(function(e)
    local id = server.requestClientScripts(e.player, "BlockDemo", scripts, {"logo.png"})
    if id then pending[id] = true end
end)

onClientScriptStatus(function(e)
    if not pending[e.id] then return end
    pending[e.id] = nil
    if e.status ~= "accepted" then return end
    e.player.giveItem("minigame:logo", 4)
    e.player.giveItem("minigame:ice", 4)
end)

registerUseBlockCallback(function(e)
    if e.blockstate.identifier == "minigame:logo" then
        print("Logo Block", e.blockstate.id, e.blockpos)
    end
    return true
end)

-- /give @s minigame:display 1
-- /give @s minigame:steps 16
-- /give @s minigame:logo 4
-- /setblock ~ ~ ~2 minigame:logo
-- /fill ~1 ~ ~2 ~3 ~ ~2 minigame:ice
