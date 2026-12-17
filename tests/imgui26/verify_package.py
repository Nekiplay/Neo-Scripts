"""Verify the Fabric mod contains the exact tested renderer and one ImGui runtime."""
from io import BytesIO
import json
from pathlib import Path
import sys
from zipfile import ZipFile


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def nested(archive):
    metadata = json.loads(archive.read("fabric.mod.json"))
    names = [entry["file"] for entry in metadata["jars"]]
    require(len(names) == len(set(names)), "Duplicate nested JAR registrations")
    require(set(names) == {n for n in archive.namelist() if n.endswith(".jar")},
            "Bundled JARs differ from fabric.mod.json")
    return [name for name in names if "imgui" in name.lower()]


mod, renderer = map(Path, sys.argv[1:])
with ZipFile(mod) as outer:
    require(outer.testzip() is None, "Damaged mod archive")
    path = "META-INF/jars/" + renderer.name
    require(nested(outer) == [path], "Expected only the renderer at the top level")
    data = outer.read(path)
    require(data == renderer.read_bytes(), "Embedded renderer differs from the tested build")

with ZipFile(BytesIO(data)) as inner:
    require(inner.testzip() is None, "Damaged renderer archive")
    parts = ("binding", "lwjgl3", "natives-linux", "natives-macos", "natives-windows")
    expected = {f"META-INF/jars/imgui-java-{part}-1.92.0.jar" for part in parts}
    require(set(nested(inner)) == expected, "Wrong ImGui bindings or native libraries")
    mixins = json.loads(inner.read("fabric-gui-imgui.mixins.json"))
    require("RenderPassMixin" in mixins["client"], "Render pass accessor is missing")
    for name in mixins["client"]:
        inner.getinfo(mixins["package"].replace(".", "/") + "/" + name + ".class")
    inner.getinfo("cn/enaium/fabric/imgui/blaze3d/Scissor.class")
    inner.getinfo("cn/enaium/fabric/imgui/TextureBindings.class")
print("Verified renderer, mixins and ImGui 1.92.0 runtime")
