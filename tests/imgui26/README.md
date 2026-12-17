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
