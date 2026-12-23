local player = require("player")

-- Press F7 to display both messages locally.
registerKeyEvent(function(key, action)
    if key ~= 296 or action ~= "Press" then return end
    player.actionBar("Checkpoint reached")
    player.title("Stage 2", "Find the exit")
end)
