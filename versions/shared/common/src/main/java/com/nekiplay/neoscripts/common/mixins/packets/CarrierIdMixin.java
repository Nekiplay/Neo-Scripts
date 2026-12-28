package com.nekiplay.neoscripts.common.mixins.packets;

import com.nekiplay.neoscripts.common.network.CarrierView;
import net.minecraft.core.IdMapper;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(IdMapper.class)
public abstract class CarrierIdMixin {
    // Both single-block updates and section deltas encode through the block state ID map.
    @ModifyVariable(method = "getId", at = @At("HEAD"), argsOnly = true)
    private Object neoScripts$state(Object value) {
        return value instanceof BlockState state && CarrierView.VANILLA.isBound()
            ? CarrierView.project(state) : value;
    }
}
