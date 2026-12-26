# 2D-шейдеры ImGui

Внутри `registerImGuiRenderEvent` вызовите `imgui.renderShader(source, options)`.
Эффект действует один кадр и обрабатывает готовый кадр ImGui этого скрипта:
фоновый draw list (в том числе `imgui.dl`) и **все окна/меню с виджетами ImGui**.
Последний вызов за кадр заменяет предыдущий. Функция возвращает `true` или
`false, сообщение`; при ошибке скрипт продолжает работать.

```lua
local imgui = require("imgui")
local dl = imgui.dl

registerImGuiRenderEvent(function()
    local ok, err = imgui.renderShader(fragment)
    if not ok then error(err) end
    dl.renderFilledRect(16, 16, 220, 72, 14, 18, 30, 235, 12)
    dl.renderText(30, 30, "Hello", 230, 240, 255, 255)
end)
```

Пример [2d_shaders.lua](2d_shaders.lua) рисует панель через `imgui.dl` и добавляет
шейдерное свечение вокруг всех пикселей ImGui. Эквивалентный вызов с именем цели:
`imgui.renderShader("2d", source, options)`; сокращения `"ui"`, `"imgui"`, `"hud"`.

## Входные данные шейдера

Аргумент `source` принимает исходный GLSL с `#version 330`, путь к файлу или таблицу
стадий `{frag = ..., vert = ...}` — как у `ctx.renderShader` для мира. Пути
считаются от каталога игры; при изменении времени записи файл перечитывается.
Опции `textures` и `condition` можно передать вторым аргументом-таблицей или внутри
таблицы с полем `source`.

| Имя | Содержимое |
|---|---|
| `InSampler` | Готовый слой ImGui этого скрипта (окна и draw list), RGBA с обычной (не премультиплицированной) альфой, размер кадра. `texCoord` 0..1 снизу-слева. |
| `SceneSampler` | Кадр под слоем ImGui: мир, руки, ванильный HUD и уже отрисованные UI предыдущих скриптов. Только для графического прохода. |
| `Globals` | Стандартный UBO: `ScreenSize`, `GameTime` и остальные поля из мира. `GameTime * 1200.0` — секунды с заворота в 20 минут. |
| `Shader2D` | UBO `Rect`/`Params`/`Color`/`Radius`. Для `imgui.renderShader` это весь кадр и нулевой радиус; для эффектов на прямоугольник — координаты эффекта. |
| `textures` | До 8 именованных текстур из `options.textures`, объявляются как `uniform sampler2D Name;`. PNG, JPEG и анимированные GIF, как в мире. |

Выход `fragColor` — цвет с обычной альфой, который накладывается на основной кадр
поверх всего отрисованного ранее: `rgb * alpha + dst * (1 - alpha)`. `alpha = 0`
ничего не меняет, `alpha = 1` заменяет пиксель. Пиксели с альфой 1 из самого ImGui
можно вернуть без изменений (`if (ui.a > 0.98) return ui;`), чтобы эффект
применялся только к краям или фону.

```lua
local textures = {
    source = "shaders/ui_fx.fsh",
    textures = { Noise = "shaders/noise.png" },
    condition = function() return player.entity ~= nil end
}
registerImGuiRenderEvent(function()
    assert(imgui.renderShader(textures))
    -- ...
end)
```

`source` в таблице и опции из мира поддерживаются: `condition` без аргументов
пропускает эффект при `false`/`nil`, `textures` передаёт именованные семплеры.
Для серверных скриптов файлы должны быть перечислены в `requestClientScript` и
обращаться к ним нужно по имени. Опции `params` (до 4 чисел) и `color`
(`{r, g, b, a}` или `[1..4]`, значения 0..1, по умолчанию 1) заполняют `Shader2D`.

## Пример: размытие фона под панелью

`InSampler` содержит только UI, а `SceneSampler` — сцену под ним. Шейдер может
заменить полупрозрачную заливку панели размытием сцены или добавить блик:

```glsl
#version 330
uniform sampler2D InSampler;
uniform sampler2D SceneSampler;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec4 ui = texture(InSampler, texCoord);
    if (ui.a < 0.01) {
        fragColor = vec4(0.0);
        return;
    }
    vec2 px = 1.0 / vec2(textureSize(SceneSampler, 0));
    vec3 scene = vec3(0.0);
    for (int y = -2; y <= 2; ++y) {
        for (int x = -2; x <= 2; ++x) {
            scene += texture(SceneSampler, texCoord + vec2(x, y) * px * 3.0).rgb;
        }
    }
    scene /= 25.0;
    fragColor = vec4(mix(scene, ui.rgb, ui.a), ui.a);
}
```

## Эффекты для окон и кнопок

`imgui.dl.renderShader(source, x, y, width, height, options)` добавляет эффект
к прямоугольнику в координатах ImGui (тех же, что у `imgui.dl.renderFilledRect`,
`imgui.getWindowPos` и `imgui.getItemRectMin`). В отличие от `imgui.renderShader`,
таких вызовов за кадр может быть несколько. Возврат — `true` или `false, сообщение`.

```lua
local ok, err = imgui.dl.renderShader(shader, x, y, width, height, {
    radius = 12,                    -- скругление в единицах ImGui
    margin = 32,                    -- запас области отсечения вокруг rect, по умолчанию 32
    under = true,                   -- под UI-слоем; по умолчанию false (поверх UI)
    params = { 1.0, hovered, 0, 0 }, -- Params.x..w в шейдере
    color = { 0.9, 0.95, 1.0, 0.9 }, -- Color.rgba в шейдере, 0..1
    textures = { Noise = "shaders/noise.png" },
    condition = function() return open end
})
```

Шейдер получает тот же `InSampler` (весь слой ImGui скрипта), `SceneSampler`
(кадр под ним), `Globals`, именованные текстуры и блок:

```glsl
layout(std140) uniform Shader2D {
    vec4 Rect;     // x, y нижнего левого угла и ширина/высота в пикселях кадра
    vec4 Params;   // params[1..4] из Lua
    vec4 Color;    // color[1..4] из Lua
    float Radius;  // скругление в пикселях кадра
};
```

`Rect` и `Radius` переводятся из координат ImGui в пиксели кадра автоматически;
`gl_FragCoord.xy` и `texCoord` в тех же пикселях/UV. Порядок отрисовки:
сначала все `under = true` эффекты (в порядке вызовов), затем слой ImGui
(окна, виджеты и `imgui.dl`), затем все `under = false` эффекты (в порядке вызовов).

* **Кнопка светится радугой.** Нарисуйте кнопку (обычную `imgui.button(...)`
  или свою через `imgui.dl`) и добавьте эффект поверх неё с прямоугольником
  кнопки. В `params` удобно передать силу и `isItemHovered()`; цвет и пульсацию
  считайте от `Globals.GameTime`.
* **Жидкое стекло (liquid glass).** Добавьте эффект с `under = true` на
  прямоугольник окна/панели: шейдер размывает и преломляет `SceneSampler`,
  рисует блик и скруглённую маску, а ImGui поверх него автоматически рисует
  текст и виджеты. Фон окна должен быть прозрачным
  (`imgui.setNextWindowBgAlpha(0)` или не рисуйте непрозрачную заливку через
  `imgui.dl`), иначе она перекроет стекло.

```lua
imgui.button("Rainbow", 190, 42)
local x1, y1 = imgui.getItemRectMin()
local x2, y2 = imgui.getItemRectMax()
imgui.dl.renderShader(rainbow, x1, y1, x2 - x1, y2 - y1, {
    radius = 8,
    margin = 48,
    params = { 1.0, imgui.isItemHovered() and 1.0 or 0.25, 0, 0 }
})
```

Полный рабочий пример со стеклянным меню и радужной кнопкой —
[2d_effects.lua](2d_effects.lua). Порядок вызовов `imgui.dl.renderShader`
относительно рисования UI не важен: эффекты раскладываются по слоям `under`/`over`.

## Стадии и вычислительные шейдеры

Как и для мира, `source` может быть таблицей стадий (`vertex`/`vert`, `fragment`/`frag`,
`geometry`/`geom`, `tess_control`/`tesc`, `tess_evaluation`/`tese`, `compute`/`comp`).
Для `compute` в `imgui.renderShader` доступен только `InSampler` на binding 0 и
`writeonly image2D` результата на binding 1 (см. [screen_compute.lua](screen_compute.lua));
`SceneSampler` и именованные текстуры в compute не передаются.
`imgui.dl.renderShader` требует графический проход. Произвольных uniform-блоков нет:
для анимации используйте `Globals.GameTime`, `Shader2D.Params`/`Color` и константы.

## Ограничения

`imgui.renderShader` обрабатывает весь кадр ImGui скрипта целиком (включая все окна),
а `imgui.dl.renderShader` — заданные прямоугольники с общим слоем `InSampler`.
Шейдера на отдельный draw-call или отдельный виджет без прямоугольника нет.
Ванильная 2D-отрисовка через `register2DRenderer` в `InSampler` не попадает —
рисуйте такие элементы через ImGui либо обращайтесь к ним через `SceneSampler`.
Для двух скриптов с разными шейдерами каждый получает свой слой и применяет
шейдеры независимо.
