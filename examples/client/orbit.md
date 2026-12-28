# Orbit

Copy [orbit.lua](orbit.lua), [orbit_view.lua](orbit_view.lua), [orbit_text.lua](orbit_text.lua) and [orbit_demo.lua](orbit_demo.lua) into `config/neoscripts/scripts/`. Use the Neo-Scripts build that supports the shader and size arguments on `imgui.dl.renderText`. Run `/lua load orbit_demo` in a world and press **O**. A six-slice wheel opens over a star field.

![Orbit with Light expanded, rendered offscreen with LuaJ, ImGui and OpenGL over a plain background](orbit.png)

| Input | Result |
| --- | --- |
| Left-click | Run an action, flip a toggle, cycle a value or enter a group. |
| Right-click a slice with a chevron | Expand or collapse its fan. Try **Light → Palette → Reef**. |
| Click the center | Go back one level. At the root, close the wheel. |
| O or Escape | Close all levels. |

Click **Signal** to mark your current coordinates. Move, reopen the wheel, then right-click **Signal** and select **Range**. The result is a straight-line distance in blocks. The mark and settings last until the script unloads. **Compass** shows a bearing measured clockwise from north. Right-click **Light** and toggle **Shaders** to try the draw-list fallback.

## Build your own wheel

Keep the three library files and create a new client script. This example uses **P**. Load a single entry script per wheel and choose an unused key. When sharing the library across modules in one script, use the same cached import.

```lua
local Orbit = require("orbit", true)
local player = require("player")
local effects = require("orbit_text")

local menu = Orbit.new({
    title = "NIGHT", key = 80, scale = 1,
    theme = {cyan = {97, 230, 255}, motion = true, sliceEffect = effects.aurora},
    items = {
        {label = "Height", icon = "pin", action = function(wheel)
            wheel:notify("Y " .. math.floor(player.getPos().y))
        end},
        {label = "Stars", icon = "star", value = true, onChange = function(enabled, wheel)
            wheel:setTheme({stars = enabled})
        end},
        {label = "Tempo", icon = "wave", choices = {"Slow", "Fast"}, onChange = function(value, wheel)
            wheel:setTheme({speed = value == "Slow" and 1 or 2})
        end},
        {label = "Size", icon = "resize", children = {
            {label = "Compact", icon = "moon", action = function(wheel) wheel:setScale(0.8) end},
            {label = "Restore", icon = "reset", action = function(wheel) wheel:setScale(1) end}
        }}
    }
})
```

Each level takes one to ten slices. Nest `children` as deeply as needed. The wheel keeps the last three rings on screen, and the center takes you back through the rest.

- Set `label` on each slice. Set `disabled = true` to block both actions and expansion.
- Use `action(wheel, item)` for a button. For a toggle, set a boolean `value`. For a cycle, supply distinct string `choices` and an optional starting `value`. A cycle defaults to the first choice.
- Setting callbacks run as `onChange(nextValue, wheel, item)` on the next client tick. Orbit writes `item.value` when the callback succeeds. Initial values do not trigger callbacks.
- Attach `children` to any slice to add a right-click fan. A group with only children also expands on left-click.
- Icons include `star`, `wave`, `pin`, `compass`, `resize`, `sun`, `reset`, `moon`, `palette` and `eye`. A custom `icon(x, y, size, rgb, item)` draws inside the ImGui callback, centered on `x, y` in display pixels.

Use `menu:open()`, `menu:close()`, `menu:back()` and `menu:isOpen()` for programmatic control. `menu:notify(text)` displays a two-second message. `menu:setScale(scale)` accepts 0.7–1.3. The wheel automatically limits its radius to keep visible fans inside the window.

`menu:setTheme(patch)` accepts the same partial settings as `theme` at creation. Use RGB arrays from 0 to 255 for `cyan`, `blue` and `lime`. Toggle `stars`, `motion` or `shaders` with booleans. Adjust `speed` from 0.25 to 2 and `intensity` from 0 to 1.

### Custom text shaders

Assign `theme.titleEffect` and `theme.sliceEffect` independently. Each takes a function receiving the animation time and accent RGB triplet. Return a shader request such as `{source = fragment, params = {time}, margin = 3}` for custom GLSL, or return `nil` for plain text. Keep the shader source constant and pass changing values through `params`. See [orbit_text.lua](orbit_text.lua) for both built-in presets and [orbit_view.lua](orbit_view.lua) for the sky, glass and icons.
