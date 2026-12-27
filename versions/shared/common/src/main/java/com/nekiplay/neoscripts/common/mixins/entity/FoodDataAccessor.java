package com.nekiplay.neoscripts.common.mixins.entity;

import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(FoodData.class)
public interface FoodDataAccessor {
    @Accessor("exhaustionLevel")
    float neoScriptsExhaustion();

    @Accessor("tickTimer")
    int neoScriptsFoodTimer();
}
