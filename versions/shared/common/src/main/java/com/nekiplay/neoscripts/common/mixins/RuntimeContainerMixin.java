package com.nekiplay.neoscripts.common.mixins;

import com.nekiplay.neoscripts.common.features.lua.RuntimeBlocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockEntityType.class)
public abstract class RuntimeContainerMixin {
    // Keep vanilla barrel storage, menu and persistence for custom barrel subclasses.
    @Inject(method = "isValid", at = @At("HEAD"), cancellable = true)
    private void neoScripts$barrel(BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this == BlockEntityTypes.BARREL && RuntimeBlocks.INSTANCE.isCarrier(state.getBlock()) &&
            RuntimeBlocks.kind(state.getBlock()) == RuntimeBlocks.Kind.CONTAINER) cir.setReturnValue(true);
    }
}
