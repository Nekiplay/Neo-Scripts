# Client scripts sent by a server

## Choosing a server policy

On the Add Server or Edit Server screen, use the **Neo Scripts** button below the resource pack setting to choose a policy for the server address. Click **Done** to save your choice.

* **Ask** (default) prompts you before running each script.
* **Deny** automatically rejects all requests.
* **Allow** automatically runs every script the server sends.

Only allow scripts from server operators you trust. Scripts can receive keystrokes, chat messages, and game world data through events. They can also send data to the connected game server. There are no limits on execution time or memory use.

Neo Scripts stores the policy for the exact address you entered in `config/neoscripts/server-scripts.properties`. Removing a server from your server list does not delete its policy. Reset the policy if the address changes hands.

Once you accept a script, you cannot unload it manually during that session. When you disconnect, the client unloads the script and every file it loaded through `modules.loadScript(path)`, including files loaded by other files.

## Client Lua API

Scripts sent by a server can use all client events and the usual functions for registering and unregistering callbacks. For example, `register2DRenderer` passes the drawing context to the callback.

```lua
local player = require("player")
local world = require("world")
local imgui = require("imgui")

register2DRenderer(function(renderer)
    local name = player.getName()
    if name then
        renderer.renderText(10, 10, name)
    end
end)
```

These scripts can use `player`, `world`, `imgui`, `modules`, `gcd` (alias `gdc`), `json`, `http`, `tcp`, `udp`, basic Lua operations, `math`, `string`, `table`, `bit32`, and logging. Only `loadScriptFromCode` and `loadScript` are available in `modules`.

The following restrictions apply to scripts sent by the server and to any code they load.

* The libraries and functions `ffi`, `os`, `fs`, `luajava`, `io`, `loadfile`, and `dofile` are unavailable.
* Scripts cannot access the `class` or `javaClass` fields or load images and fonts outside the server asset directory.
* Scripts cannot use `player.network`, `player.sendCommand`, `player.runAsync`, `player.runSync`, `player.runLater`, or `player.runRepeating`.

### Network access

Server-provided scripts can make outbound HTTP, HTTPS, TCP, and UDP connections to the current game server. Use the connected IP address or the server hostname if it resolves only to that address. HTTP redirects, proxy methods, listening sockets, HTTP servers, and local address queries are disabled for these scripts. Disconnecting closes their network clients.

### Loading code and helper files

In client Lua, `require("modules").loadScriptFromCode("return 2 + 3")` runs the code in the calling script's environment and returns `5`.

To make a helper file available, place it in `config/neoscripts/server-modules`. Any accepted script from any server can run it with `require("modules").loadScript("helper.lua")`. **Keep secrets out of this directory.**

For `modules.loadScript`, only Lua source files with the `.lua` extension and a maximum size of 30,000 bytes are allowed. The filename before the extension must contain 1 to 64 ASCII letters, digits, hyphens, or underscores. Subdirectories, symbolic links, and bytecode are unsupported.

### Images and fonts

Neo Scripts creates `config/neoscripts/server-modules` on both the server and the client. A server can attach files to a script request by passing a list of filenames as the fourth argument. Place the files in that directory on the server first.

```lua
local server = require("server")
onPlayerJoin(function(event)
    server.requestClientScript(event.player, "welcome", [[
        local imgui = require("imgui")
        local font
        registerImGuiInitEvent(function()
            font = imgui.createFontObject("heading.ttf", false, true, 18)
        end)
        register2DRenderer(function(renderer)
            renderer.renderImage("logo.png", 10, 10, 64, 64)
        end)
    ]], { "logo.png", "heading.ttf" })
end)
```

The client requests the files only after the player accepts the script or the server policy allows it. The script starts after all files pass validation. Use filenames without directory components in `renderImage`, `loadImage`, and `createFontObject`. A script and its helper scripts share the same assets. If an asset was not sent, the client looks for a file with that name directly in its own `server-modules` directory.

Downloads and validated copies use a temporary subdirectory per request. Disconnecting removes these files and leaves user-installed files intact, even if they have the same names. The server cannot upload Lua or arbitrary files through the asset transfer.

* Supported formats are PNG, JPEG (`.jpg` or `.jpeg`), TTF, and OTF. Use 1 to 64 ASCII letters, digits, hyphens, or underscores before the extension.
* Each request can include up to 16 files, with a limit of 8 MiB per file and 16 MiB total. The client also applies the size limits to decoded images re-encoded as PNG and to local assets used by that script.
* Images are limited to 4,096 pixels per side and 8,388,608 pixels in total. Font sizes range from 1 to 256 pixels.

## Server Lua API

`server.requestClientScript(player, name, source)` returns a request ID or `nil` if the player is unavailable or already has a pending request. The name must contain 1 to 48 ASCII letters, digits, periods, hyphens, or underscores. The Lua source must be at most 30,000 bytes when encoded as UTF-8. See [client_script.lua](examples/server/client_script.lua) for an example.

You can pass `event.player` directly from `onPlayerJoin` without adding a delay. After issuing the request ID, the server checks on each tick for up to 5 seconds for the player to finish joining and the channel to register.

### Request status

`onClientScriptStatus(function(event) ... end)` receives `event.player`, `event.id`, and `event.status`. The script that created the request receives this event once per request.

| Status | Meaning |
|---|---|
| accepted | The client reported that the script started successfully. |
| declined | The player declined the request, closed the prompt, or blocked scripts from this server. |
| unavailable | The Neo Scripts channel is unavailable. The player may not have the mod installed. |
| timeout | The client did not respond within 70 seconds of the request, or the prompt expired. The client may be running an older version of the mod. |
| busy | The client is already handling a request or has temporarily limited how often prompts can appear. |
| error | The server could not send the script or the client could not start it. |
| disconnected | The connection closed before the client responded. |

Clients can forge responses. Do not use the reported status to grant permissions or determine whether a player is cheating.
