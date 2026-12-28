package com.nekiplay.neoscripts.common.mixins;

import com.nekiplay.neoscripts.common.features.lua.RuntimeBlocks;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FenceBlock.class)
public abstract class RuntimeFenceMixin {
    // Match wooden fences in both directions without syncing custom entries in vanilla tags.
    @Inject(method = "isSameFence", at = @At("HEAD"), cancellable = true)
    private void neoScripts$connect(BlockState other, CallbackInfoReturnable<Boolean> cir) {
        var self = (FenceBlock) (Object) this;
        boolean custom = RuntimeBlocks.INSTANCE.isCarrier(self);
        boolean neighbor = other.getBlock() instanceof FenceBlock && RuntimeBlocks.INSTANCE.isCarrier(other.getBlock());
        if (custom || neighbor) {
            cir.setReturnValue((custom || self.defaultBlockState().is(BlockTags.WOODEN_FENCES))
                && (neighbor || other.is(BlockTags.WOODEN_FENCES)));
        }
    }
}
