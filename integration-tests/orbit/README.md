# Orbit checks

Run these commands from the Neo-Scripts repository root using JDK 25.

## Lua controls

```sh
java -cp libs/luaj-jse-3.0.2.jar integration-tests/orbit/Check.java
```

This runs the demo, controller, view and presets with the mod's LuaJ runtime. Mock game and ImGui callbacks exercise the input events, fan geometry, per-tick actions, resize handling, configuration errors, shader switch, fallback drawing and cursor cleanup. The same test also runs with `lua integration-tests/orbit/check.lua`.

## Native ImGui glyphs

After a Fabric build, the following Linux commands use the actual packaged ImGui bindings and renderer classes. Set `artifact` to the newly built JAR if the mod version changes.

```sh
artifact=build/libs_fabric/neoscripts-fabric-26.2-1.2.2.1.0.1.jar
mkdir -p build/orbit/test
unzip -oqj "$artifact" 'META-INF/jars/imgui-java-*.jar' -d build/orbit/test
java --enable-native-access=ALL-UNNAMED -cp "$artifact:build/orbit/test/*" versions/shared/common/src/test/java/com/nekiplay/neoscripts/client/imgui/GlyphAtlasTest.java
```

The test creates two ImGui contexts without a window. It checks row wrapping, label clipping, overflow rejection, font texture identity and preservation of the original draw data. Success exits silently.

## In-game checks

1. Follow the [demo instructions](../../examples/client/orbit.md). Check that O leaves chat and inventory screens alone. In a world, confirm that moving the cursor over a slice lights only that slice.
2. Right-click Light, then Palette. Select Reef. Check that the tint changes and both outer arcs stay aligned. Click the hub twice and press Escape. Check that clicking the wheel did not attack or use an item and that camera control returns.
3. Disable shaders through Light. Check that icons, labels, fans and the star backdrop still work. Unload the open menu and verify cursor cleanup.
4. Load [imgui_text.lua](../../examples/client/imgui_text.lua) with orbit_text.lua beside it. Check the moving title and both window labels. Move or clip the window and verify that the letters follow it. Repeat on OpenGL and Vulkan.
