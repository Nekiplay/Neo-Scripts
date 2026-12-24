-- Send Lua source to a joining client. The client decides whether to run it.
local server = require("server")
local pending = {}

onClientScriptStatus(function(event)
    local name = pending[event.id]
    if not name then return end
    pending[event.id] = nil
    print(("Client script for %s — %s"):format(name, event.status))
end)

onPlayerJoin(function(event)
    local id = server.requestClientScript(event.player, "welcome", [[
        print("Welcome to the server!")
    ]])
    if not id then
        print("Could not queue client script for", event.name)
        return
    end
    pending[id] = event.name
    print("Queued client script for", event.name, id)
end)
