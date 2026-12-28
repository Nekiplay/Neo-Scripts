<div align="center">
    <a href="https://modrinth.com/mod/hypixel-cry"><img src="https://img.shields.io/modrinth/dt/s423R7PC?logo=modrinth" alt="Downloads"/></a>
	<a href="https://modrinth.com/mod/hypixel-cry"><img src="https://img.shields.io/modrinth/game-versions/s423R7PC" alt="Versions"/></a>
	<a href="https://GitHub.com/Nekiplay/Hypixel-Cry/issues/"><img src="https://img.shields.io/github/issues/Nekiplay/Hypixel-Cry" alt="GitHub issues"/></a>
	<a href="https://github.com/Nekiplay/Hypixel-Cry/stargazers"><img src="https://badgen.net/github/stars/Nekiplay/Hypixel-Cry" alt="GitHub stars"/></a><br/>
</div>

## Optional client installation

Players with and without Neo Scripts can share a dedicated server. No JVM flag or mode file is needed. Use the current connection's Lua channel to choose a client feature or a vanilla fallback.

```lua
local server = require("server")
local packets = require("packets")

local function showWelcome(player)
    if server.hasNeoScripts(player) then
        packets.sendToClient(player, "welcome", "Welcome!")
    else
        server.openBook(player, "Welcome!")
    end
end
```

`server.hasNeoScripts(player)` accepts a player entity, name or UUID. It returns false for offline players and while the channel is unavailable. Negotiation can finish several ticks after join, so check again when using the feature. Channel support is not proof of client identity.

Send common scripts with `server.requestClientScripts` and wait for `accepted` before giving the player custom items. See `examples/server/common_blocks.lua`. Players without the mod see the corresponding vanilla shapes, including stone, stone stairs, slabs, fences, doors, trapdoors, barrels and crafting tables. Server physics still apply, so custom shapes and movement can differ from client predictions. This fallback covers Neo Scripts runtime slots only. Other mods and custom registry entries added by startup scripts may still require matching client content.

# Building Neo Scripts

Use JDK 25. Run `./gradlew build` or `.\gradlew.bat build` on Windows.
The six mod JARs go to `build/libs_fabric/` and `build/libs_neoforge/`.

| Minecraft | Fabric | NeoForge |
| --- | --- | --- |
| 26.4.1 | `:fabric264:build` | `:neoforge264:build` |
| 26.4 | `:fabric264:build` | `:neoforge264:build` |
| 26.3 | `:fabric263:build` | `:neoforge263:build` |
| 26.2 | `:fabric:build` | `:neoforge:build` |

Minecraft 26.4 and 26.4.1 use the same build artifacts.

See [the source layout](versions/README.md) for shared code and version-specific files.

# Features
### Commands:
- /lua - Lua API control on client-side
- /slua - Lua API control on server-side

### Misc:
- [Lua GUI buttons](GuiButtons.md) · [Example](examples/client/gui_buttons.lua)
- [Orbit radial menu and customization guide](examples/client/orbit.md) · [ImGui text shaders](examples/client/imgui_text.lua)
- [Lua wheel example](examples/client/keyvent_wheel.lua)
- [Lua API](https://neoscripts.qzz.io/wiki/26.2), [Forum](https://neoscripts.qzz.io/), [Discord](https://discord.gg/GHXSpYAEgh)

### Uses:
- [Custom LuaJ](https://github.com/Nekiplay/luaj)
- [ImGUI Java](https://github.com/SpaiR/imgui-java)
- [Deep Java Library](https://djl.ai/)
- [CatBoost](https://catboost.ai/)
