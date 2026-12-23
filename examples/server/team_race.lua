-- Load with /slua load team_race. A referee awards points with /racepoint.
local server = require("server")
local board = require("scoreboard")
local previous = board.getDisplay("sidebar")
local teams, scores, winner = {}, nil, nil

-- Never take ownership of an existing team or objective.
assert(not board.getTeam("race_red") and not board.getTeam("race_blue")
    and not board.getObjective("race_points"), "Team race names are already in use")

registerUnloadCallback(function()
    if scores then
        local current = board.getDisplay("sidebar")
        if current and current.name == scores.name then
            board.setDisplay("sidebar", previous)
        end
        board.removeObjective(scores)
    end
    for _, team in pairs(teams) do team:remove() end
end)

for _, color in ipairs({ "red", "blue" }) do
    local team = assert(board.createTeam("race_" .. color, color:upper()))
    teams[color] = team
    team.color = color
    team.prefix = "[" .. color:upper() .. "] "
    team.friendlyFire = false
    team.collisionRule = "never"
end

scores = assert(board.createObjective("race_points", "dummy", "First to 5"))
local function reset()
    winner = nil
    scores.displayName = "First to 5"
    scores:setLine("red", "Red", 0)
    scores:setLine("blue", "Blue", 0)
end
reset()
board.setDisplay("sidebar", scores)

assert(registerCommand("raceside", function(name, args, sender, ctx)
    if not ctx.player then ctx.reply("Players only.") return false end
    local current = board.getPlayerTeam(ctx.player)
    if current and current.name ~= "race_red" and current.name ~= "race_blue" then
        ctx.reply("Leave your existing team first.")
        return false
    end
    if args[1] == "leave" then
        return board.removePlayerFromTeam(ctx.player)
    end
    local team = teams[args[1]]
    if not team then ctx.reply("Usage: /raceside red|blue|leave") return false end
    team:addPlayer(ctx.player)
    ctx.reply("Joined " .. team.displayName)
end, function(info)
    if info.argIndex == 1 then return { "red", "blue", "leave" } end
end))

assert(registerCommand("racepoint", function(name, args, sender, ctx)
    if args[1] == "reset" then reset() return end
    if winner then ctx.reply("Start another round with /racepoint reset.") return false end
    local color = args[1]
    if not teams[color] then ctx.reply("Usage: /racepoint red|blue|reset") return false end
    local points = scores:incrementScore(color)
    if points >= 5 then
        winner = color
        scores.displayName = teams[color].displayName .. " wins!"
        server.broadcast(scores.displayName)
    end
end, function(info)
    if info.argIndex == 1 then return { "red", "blue", "reset" } end
end, true))
