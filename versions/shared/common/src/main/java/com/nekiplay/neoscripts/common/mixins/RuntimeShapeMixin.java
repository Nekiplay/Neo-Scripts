package com.nekiplay.neoscripts.common.mixins;

import com.nekiplay.neoscripts.common.features.lua.RuntimeBlocks;
import com.nekiplay.neoscripts.common.features.lua.RuntimeItems;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.List;

@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class RuntimeShapeMixin {
    @Shadow protected abstract BlockState asState();

    @Unique
    private RuntimeItems.Definition neoScripts$shape() {
        var entry = RuntimeBlocks.INSTANCE.definition(asState());
        if (entry == null) return null;
        var kind = entry.getBlock().getKind();
        return kind == RuntimeBlocks.Kind.BLOCK || kind == RuntimeBlocks.Kind.STAIRS ? null : entry;
    }

    @Inject(method = "getDrops", at = @At("HEAD"), cancellable = true)
    private void neoScripts$drops(CallbackInfoReturnable<List<ItemStack>> cir) {
        var entry = neoScripts$shape();
        if (entry == null) return;
        var state = asState();
        var kind = entry.getBlock().getKind();
        if (kind == RuntimeBlocks.Kind.DOOR &&
                state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
            cir.setReturnValue(List.of());
        } else if (kind == RuntimeBlocks.Kind.SLAB &&
                state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE) {
            cir.setReturnValue(List.of(entry.stack(), entry.stack()));
        } else {
            cir.setReturnValue(List.of(entry.stack()));
        }
    }

    @Inject(method = "getCloneItemStack", at = @At("HEAD"), cancellable = true)
    private void neoScripts$pick(CallbackInfoReturnable<ItemStack> cir) {
        var entry = neoScripts$shape();
        if (entry != null) cir.setReturnValue(entry.stack());
    }

    @Inject(method = "getDestroySpeed", at = @At("HEAD"), cancellable = true)
    private void neoScripts$hardness(CallbackInfoReturnable<Float> cir) {
        var entry = neoScripts$shape();
        if (entry != null) cir.setReturnValue(entry.getBlock().getHardness());
    }

    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
        at = @At("HEAD"), cancellable = true)
    private void neoScripts$collision(CallbackInfoReturnable<VoxelShape> cir) {
        var entry = neoScripts$shape();
        if (entry != null && !entry.getBlock().getCollision()) cir.setReturnValue(Shapes.empty());
    }
}
