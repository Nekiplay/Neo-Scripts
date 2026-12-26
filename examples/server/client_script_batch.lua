-- Один запрос и одно подтверждение для двух скриптов и трёх модулей.
local server = require("server")
local pending = {}

local scripts = {
    {
        file = "hud/main.lua",
        lines = {
            'local theme = require("theme", true)',
            'local shared = require("shared", true)',
            'print(shared.title, theme.color)',
        }
    },
    {
        file = "menu/main.lua",
        lines = [[
            local theme = require("theme", true)
            local shared = require("shared", true)
            print(shared.title, theme.color)
        ]]
    }
}

local files = {
    {file = "hud/theme.lua", lines = 'return {color = "blue"}'},
    {file = "menu/theme.lua", lines = 'return {color = "green"}'},
    {file = "shared.lua", lines = 'return {title = "Neo Scripts"}'},
    -- Можно добавить файлы из config/neoscripts/server-modules/
    -- "logo.png", "ui.ttf", "hud/icons.lua",
}

onPlayerJoin(function(event)
    local id = server.requestClientScripts(event.player, "welcome", scripts, files)
    if id then pending[id] = true end
end)

onClientScriptStatus(function(event)
    if not pending[event.id] then return end
    pending[event.id] = nil
    print("welcome", event.id, event.status)
end)
