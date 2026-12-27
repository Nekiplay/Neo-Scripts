<div align="center">
    <a href="https://modrinth.com/mod/hypixel-cry"><img src="https://img.shields.io/modrinth/dt/s423R7PC?logo=modrinth" alt="Downloads"/></a>
	<a href="https://modrinth.com/mod/hypixel-cry"><img src="https://img.shields.io/modrinth/game-versions/s423R7PC" alt="Versions"/></a>
	<a href="https://GitHub.com/Nekiplay/Hypixel-Cry/issues/"><img src="https://img.shields.io/github/issues/Nekiplay/Hypixel-Cry" alt="GitHub issues"/></a>
	<a href="https://github.com/Nekiplay/Hypixel-Cry/stargazers"><img src="https://badgen.net/github/stars/Nekiplay/Hypixel-Cry" alt="GitHub stars"/></a><br/>
</div>

# Building Neo Scripts

Use JDK 25. Run `./gradlew build` or `.\gradlew.bat build` on Windows.
The six mod JARs go to `build/libs_fabric/` and `build/libs_neoforge/`.

| Minecraft | Fabric | NeoForge |
| --- | --- | --- |
| 26.2 | `:fabric:build` | `:neoforge:build` |
| 26.3 | `:fabric263:build` | `:neoforge263:build` |
| 26.4 | `:fabric264:build` | `:neoforge264:build` |

See [the source layout](versions/README.md) for shared code and version-specific files.

# Features
### Commands:
- /lua - Lua API control on client-side
- /slua - Lua API control on server-side

### Misc:
- [Lua GUI buttons](GuiButtons.md) · [Example](examples/client/gui_buttons.lua)
- [Lua wheel example](examples/client/keyvent_wheel.lua)
- [Lua API](https://neoscripts.qzz.io/wiki/26.2), [Forum](https://neoscripts.qzz.io/), [Discord](https://discord.gg/GHXSpYAEgh)

### Uses:
- [Custom LuaJ](https://github.com/Nekiplay/luaj)
- [ImGUI Java](https://github.com/SpaiR/imgui-java)
- [Deep Java Library](https://djl.ai/)
- [CatBoost](https://catboost.ai/)
