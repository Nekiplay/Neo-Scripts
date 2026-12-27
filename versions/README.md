# Minecraft versions

Each version has a `fabric` project, a `neoforge` project and a `common` directory.
The loader projects carry their own `gradle.properties` and access rules.
Their Gradle scripts live in `shared/fabric` and `shared/neoforge`.

| Source under `versions/` | Included in |
| --- | --- |
| `shared/common/src/main/` | All six builds |
| `shared/fabric/src/main/` | All Fabric builds |
| `shared/neoforge/src/main/` | All NeoForge builds |
| `26.3/common/src/main/` | Both 26.3 builds |
| `26.3/fabric/src/main/` | Fabric 26.3 only |

The same layout applies to 26.2, 26.4 and NeoForge. Use `java`, `kotlin` and `resources` under `src/main`.
Add new loader-independent code once in `shared/common`. A class with different implementations
across versions belongs in each version's `common` directory with the same package and class name.
Keep its callers in `shared`. The ImGui `ScriptRenderer` is an example.

The shared sources compile directly for 26.2. For 26.3 and 26.4, `prepareSources` automatically
maps moved graphics classes using `gradle/renderpearl.properties`. For small API differences,
a shared file can select a few lines by version.

```kotlin
// #if MC_26_2
val minimized = window.isMinimized
// #else
//| val minimized = window.isIconified
// #endif
```

Use `// #if MC_26_3` and `//|` for code shared by 26.3 and 26.4. Keep blocks separate without nesting.
Gradle writes the selected source to the project's `build/generated/port` directory.
Always edit the source under `src/main`.
