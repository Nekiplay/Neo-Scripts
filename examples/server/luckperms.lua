local server = require("server")
local lp = require("luckperms") -- also available as server.luckPerms

onPlayerJoin(function(event)
    print("World folder", server.getWorldFolder())
    if not lp.isAvailable() then return end

    -- Player queries accept an online player, name, or UUID string.
    local group = lp.getPrimaryGroup(event.player)
    if not group then return end

    print(event.name, group, table.concat(lp.getGroups(event.player), ", "))
    print("Player permission", lp.hasPermission(event.player, "arena.join"))
    print("Group permission", lp.groupHasPermission(group, "arena.join"))

    -- Includes online players who inherit this group.
    for _, player in ipairs(lp.getPlayersInGroup(group)) do
        print(player.uuid)
    end
end)
