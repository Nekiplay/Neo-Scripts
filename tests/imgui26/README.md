# Fabric 26.2 ImGui regression checks

The ImGui fork starts at Enaium's 1.1.0 Vulkan implementation (65e2b70) and includes the upstream 26.2 Y-coordinate correction (b43f8c1). The fork also clips draw commands against the active render area. This covers the reported 1920×1080 ImGui frame being submitted to a 941×508 pass after resize.

## Build from source

Use JDK 25 with this Neo-Scripts checkout and the sibling directory `../fabric-mod-ImGui` on branch `fix/26.2-scissor` at commit `c538e55`. Run from Neo-Scripts. The standalone build targets only Minecraft 26.2 and uses the Neo-Scripts Gradle wrapper.

```sh
bash gradlew -p ../fabric-mod-ImGui/standalone jar scissorTest
bash gradlew :fabric:jar
renderer=../fabric-mod-ImGui/standalone/build/libs/fabric-gui-imgui-neo-26.2.2+neo.imgui.1.92.0.jar
mod=build/libs_fabric/neoscripts-fabric-26.2-1.2.2.0.7.1.jar
python3 tests/imgui26/verify_package.py "$mod" "$renderer"
```

For another renderer location, pass `-PimguiLibsDir=/absolute/path/to/standalone/build/libs` to the Neo-Scripts build. The package check compares the embedded renderer byte for byte with the tested build and checks the accessor, clipping class, bindings and natives.

## Headless font check on Linux

With the renderer variable above, run the following. Substitute a readable TTF file if Open Sans is unavailable.

```sh
mkdir -p build/imgui26/native-check
unzip -jo "$renderer" 'META-INF/jars/imgui-java-binding*.jar' 'META-INF/jars/imgui-java-natives-linux*.jar' -d build/imgui26/native-check
java --enable-native-access=ALL-UNNAMED -cp 'build/imgui26/native-check/*' tests/imgui26/FontTest.java /usr/share/fonts/TTF/OpenSans-Regular.ttf
```

Both source builds, ten clipping assertions, the headless font check, package verification and Lua syntax checks passed locally. The headless tests do not start a GPU or apply Minecraft mixins.

## In-game checks still pending

Use a separate Fabric 26.2 instance. Replace the stock Neo-Scripts JAR with the built mod. They have the same filename. The renderer is already included. Copy both Lua scripts to `config/neoscripts/scripts/` and set the font path in `font.lua` to an existing TTF.

Run each check on OpenGL and Vulkan. Restart Minecraft between backends and verify the actual backend on the debug screen. Check the client log for initialization errors, callback exceptions and mixin failures.

1. Run `/lua load clip`. Expect three green labels and a small green bar below them. A red bar indicates a fully clipped command was drawn. Resize from 1920×1080 to near 941×508, toggle fullscreen and restore. The bar should remain below the labels. Run `/lua unload clip`.
2. Run `/lua load font`. Expect small, large and restored text with a PASS label. Unload with `/lua unload font` and load again. Check for missing glyphs, a missing window or a font error.

## Transparent pictures

The image test uses `alligator.png` and `angry_archeologist.png` from the local mob repository. It does not redistribute either file. Set `MOBS` to the absolute path of the directory containing both PNGs.

```sh
bash gradlew -p ../fabric-mod-ImGui/standalone imageTest --args="\"$MOBS\""
```

This checks transparency with Minecraft's image decoder, texture ID reuse, closed handle cleanup and native ImGui draw commands using stand-ins for GPU resources. Expected draw order is font, alligator, archeologist, alligator, font.

For the GPU check, use the same test instance as above with the files in `config/neoscripts/item-repo/mobs/`. Copy `images.lua` to `config/neoscripts/scripts/` and run `/lua load images` on each backend. Move the ImGui window away from the top left to see the background draw list. Look for both mobs over a checkerboard, readable text below, and a window with both pictures plus an enlarged crop of the alligator's center. Press **Release and reload** several times. Both images should stay distinct and the text should remain readable. Run `/lua unload images` and load again to exercise cleanup.

## Nearest player or mob

Use the new Fabric JAR and copy only `nearest.lua` into `config/neoscripts/scripts/`. Run `/lua load nearest` in a world. The overlay follows the closest living player or mob in the client's loaded entities by 3D distance, without a line-of-sight filter. It excludes the local player, armor stands and dropped items. Run `/lua unload nearest` to remove it.

The top panel shows the entity name, range, health, coordinates, armor, hands and available effect icons. Players have a face with hat overlay, a flat skin sheet and any cape or elytra textures Minecraft supplies. Mobs show their renderer's base texture sheet. Some renderers use extra layers or procedural geometry. An unresolved preview displays a question mark.

- `world.getNearestPlayerOrMob()` returns an entity and distance in blocks, or nil.
- `textures.entity(entity)` resolves the current base texture. `textures.skin`, `textures.head`, `textures.cape` and `textures.elytra` accept a player entity or a name from the current server's player list. Name lookups can start before the player appears.
- `textures.resource("minecraft:textures/mob_effect/speed.png")` follows a resource in the active packs.
- Pass the handle itself to `imgui.image`, `imgui.dl.renderImage` or `imgui.dl.renderImageQuad`. A numeric ID alone cannot describe the face and hat UVs. Reuse handles between frames. The binding is refreshed on demand each frame, including after a texture replacement.
- `isReady()`, `getState()`, `getId()`, `getWidth()` and `getHeight()` report the current handle. The states are `pending`, `ready` and `released`. An absent cape can stay pending. Minecraft may supply a default skin while downloading the custom one. Calling `release()` on a borrowed handle leaves Minecraft's texture intact.

Run `lua tests/imgui26/nearest_test.lua` from the checkout for simulated callback checks. For an in-game check, approach another player and then a mob, reload resource packs with F3+T, and leave the world. Check the target changes, skin refresh and overlay removal on both graphics backends.

### Equipment and server resource packs

Update both the mod and the script. The equipment row uses the native HUD callback and calls `ctx.renderItemStack(x, y, stack, scale, owner, decorations)`. The first four arguments remain compatible with existing scripts. Passing the owner selects Minecraft's holder-aware GUI item renderer. Set the last argument to true for counts and durability bars. The coordinates and scale are in GUI units. `ctx.getWindowScale()` includes the logical screen width and height for alignment with ImGui.

The six slots use the original stacks from the client every frame, including their components. This gives active packs the same model selection path used for GUI items. The HUD does not reconstruct items from IDs or cache a single atlas sprite. Inventory icons can differ from worn armor or first-person models. Only equipment sent to the client can be shown.

In a world with the server pack loaded, compare the six slots against known equipment. Check a custom head, a pack-specific item, both hands, a stack count, and an item swap. Reload the pack and change the GUI scale. Confirm the icons stay aligned and empty slots clear. The Lua tests check argument forwarding and layout with simulated stacks. They do not measure actual GPU output.
