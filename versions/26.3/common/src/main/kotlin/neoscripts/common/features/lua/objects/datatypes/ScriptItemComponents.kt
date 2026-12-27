package com.nekiplay.neoscripts.common.features.lua.objects.datatypes

import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.Item
import net.minecraft.world.item.component.Compostable
import net.minecraft.world.item.component.CookingFuel
import net.minecraft.world.level.storage.loot.providers.number.floats.ResolvableFloat
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt
import java.util.IdentityHashMap

object ScriptItemComponents {
    // Vanilla stores a layer count. Keep the Lua probability on the default
    // component instance so other mods' equal-valued components stay untouched.
    private val chances = IdentityHashMap<Compostable, Float>()

    @Synchronized
    fun apply(props: Item.Properties, burnTime: Int?, chance: Float?) {
        if (burnTime != null && burnTime > 0) {
            props.component(DataComponents.COOKING_FUEL, CookingFuel(
                ResolvableInt.Constant(burnTime.coerceAtMost(32767)), ResolvableFloat.Constant(1f)))
        }
        if (chance != null) {
            val component = Compostable(ResolvableInt.Constant(1))
            chances[component] = chance.coerceIn(0f, 1f)
            props.component(DataComponents.COMPOSTABLE, component)
        }
    }

    @JvmStatic @Synchronized
    fun chance(component: Compostable): Float? = chances[component]
}
