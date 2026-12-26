-- Положите файлы в папку shaders в каталоге игры. Запустите один раз.
local textures = require("textures")
textures.replace("block", "minecraft:diamond_ore", "shaders/ore.gif")
textures.replace("item", "minecraft:diamond", "shaders/diamond.png")
textures.replace("entity", "minecraft:zombie/zombie", "shaders/zombie.png")
