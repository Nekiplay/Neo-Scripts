-- Only the joining player sees these messages.
onPlayerJoin(function(event)
    event.player.sendMessage("Hello, " .. event.name .. "!")
    event.player.actionBar("Use /help to see commands")
    event.player.title("Welcome", event.name)
end)
