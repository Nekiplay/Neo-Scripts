package com.nekiplay.neoscripts.common.mixins;

import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.ScriptItemComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.component.Compostable;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ComposterBlock.class)
abstract class ScriptComposterMixin {
    @Inject(method = "addLayer", at = @At("HEAD"), cancellable = true)
    private static void neo$chance(Entity source, BlockState state, ServerLevel level, BlockPos pos,
                                   Compostable component, CallbackInfoReturnable<BlockState> ci) {
        Float chance = ScriptItemComponents.chance(component);
        if (chance != null && (chance <= 0 || (state.getValue(ComposterBlock.LEVEL) > 0
                && level.getRandom().nextFloat() >= chance))) ci.setReturnValue(state);
    }
}
