# Кнопки в интерфейсе Minecraft 26.2

Клиентский API для Fabric и NeoForge. Сохраните [пример](examples/client/gui_buttons.lua) в
`config/neoscripts/scripts` и загрузите через `/lua`. Пример отправляет команды
Hypixel только при нажатии ПКМ на Menu или ЛКМ на Bazaar.

```lua
local player = require("player")

local function shortcuts(gui)
    if gui.screen ~= "InventoryScreen" then return end
    gui.button {
        x = gui.left + gui.imageWidth + 4, y = gui.top,
        width = 64, height = 20, text = "Bazaar",
        tooltip = "Открыть /bz", hoverBackground = 0xFF175A44,
        onClick = function(key, x, y)
            if key == 0 then player.sendCommand("/bz") end
        end
    }
end
registerGuiButtons(shortcuts)
-- unregisterGuiButtons(shortcuts)
```

Функция вызывается каждый кадр для текущего экрана. Вызывайте `gui.button` через точку
внутри этой функции. Кнопка существует, пока вы её рисуете. Состояние меню, таймеры
и переключатели храните в локальных переменных вне функции. При выгрузке скрипта
обработчики снимаются автоматически.

## Выбор экрана

| Поле | Значение |
| --- | --- |
| `screen`, `className` | Короткое и полное имя Java-класса экрана |
| `title` | Заголовок без оформления, зависит от языка и сервера |
| `width`, `height` | Размер всего экрана в единицах GUI |
| `mouseX`, `mouseY` | Координаты мыши от верхнего левого угла экрана |
| `container` | Экран наследует AbstractContainerScreen |
| `left`, `top`, `imageWidth`, `imageHeight` | Положение и размер панели контейнера. На остальных экранах соответствуют всему экрану |

Для меню конкретного сервера можно проверить
`if not gui.container or not gui.title:find("Bazaar", 1, true) then return end`.
Для привязки к правому нижнему углу экрана вычтите размеры кнопки и отступ из
`gui.width` и `gui.height`. Учитывайте доступное место при изменении масштаба GUI.

## Параметры gui.button

| Поля | Назначение |
| --- | --- |
| `x`, `y` | Обязательные координаты верхнего левого угла в единицах GUI |
| `width`, `height` | Размер области клика, по умолчанию 80 × 20 |
| `visible`, `enabled` | По умолчанию true. Скрытая кнопка пропускает клики, отключённая блокирует их |
| `text`, `tooltip` | Текст по центру и подсказка при наведении |
| `background`, `hoverBackground`, `disabledBackground` | Цвета фона в формате 0xAARRGGBB |
| `border`, `borderWidth` | Цвет и толщина рамки. Укажите 0 для толщины, чтобы убрать рамку |
| `textColor`, `shadow` | Цвет текста и тень |
| `onClick(key, x, y)` | Нажатие мыши и координаты курсора. ЛКМ = 0, ПКМ = 1, средняя = 2 |
| `draw(renderer, options, hovered)` | Полностью заменяет стандартный рисунок. Получает исходную таблицу параметров |

`gui.button` возвращает признак наведения. При пересечении кнопок нажатие получает
последняя нарисованная кнопка. Нажатие и отпускание не передаются слоту под ней.
Для нестандартной формы область клика остаётся прямоугольной.

В `draw` доступен тот же рендерер, что в `register2DRenderer`. Например,
`renderer.renderImage("icon.png", options.x + 2, options.y + 2, 16, 16)`
рисует иконку. Также доступны `renderItemStack`, `renderLine`, `renderPolygon`,
`renderRect` и `renderText`. Используйте рендерер только в текущем кадре.
