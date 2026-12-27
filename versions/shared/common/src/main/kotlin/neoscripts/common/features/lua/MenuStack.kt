package com.nekiplay.neoscripts.common.features.lua

import com.nekiplay.neoscripts.client.sugar.toComponent
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaItemStack
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.ItemLore
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue

internal fun menuStack(entry: LuaValue, count: LuaValue): ItemStack {
    val item = if (entry.istable()) entry.get("item").let { if (it.isnil()) entry.get("id") else it } else entry
    val stack = when {
        item.isnil() -> ItemStack.EMPTY
        item is LuaItemStack -> item.stack.copy()
        else -> {
            val key = Identifier.tryParse(item.checkjstring()) ?: throw LuaError("Invalid item ID")
            val holder = BuiltInRegistries.ITEM.get(key).orElseThrow { LuaError("Unknown item: $key") }
            ItemStack(holder.value())
        }
    }
    if (entry.istable()) {
        if (!stack.isEmpty) {
            stack.count = entry.get("count").optint(stack.count).coerceIn(1, stack.maxStackSize)
            entry.get("name").toComponent()?.let { stack.set(DataComponents.CUSTOM_NAME, it) }
            val lore = entry.get("lore")
            if (!lore.isnil()) {
                val lines = lore.checktable()
                if (lines.length() > 256) throw LuaError("Menu lore exceeds 256 lines")
                val text = (1..lines.length()).map {
                    lines.get(it).toComponent() ?: throw LuaError("Expected text in lore line $it")
                }
                stack.set(DataComponents.LORE, ItemLore(text, text))
            }
            val glow = entry.get("glow")
            if (!glow.isnil()) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, glow.checkboolean())
        }
    }
    if (!stack.isEmpty && !count.isnil()) stack.count = count.checkint().coerceIn(1, stack.maxStackSize)
    return stack
}
