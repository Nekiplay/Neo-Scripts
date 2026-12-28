package com.nekiplay.neoscripts.common.mixins.packets;

import com.nekiplay.neoscripts.common.features.lua.RuntimeBlocks;
import com.nekiplay.neoscripts.common.network.CarrierView;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

@Mixin(ItemStack.class)
public abstract class CarrierStackMixin {
    @ModifyReturnValue(method = "createOptionalStreamCodec", at = @At("RETURN"))
    private static StreamCodec<RegistryFriendlyByteBuf, ItemStack> neoScripts$codec(
            StreamCodec<RegistryFriendlyByteBuf, ItemStack> codec) {
        return codec.map(stack -> stack, CarrierStackMixin::neoScripts$stack);
    }

    @org.spongepowered.asm.mixin.Unique
    private static ItemStack neoScripts$stack(ItemStack stack) {
        if (!CarrierView.VANILLA.isBound() || !(stack.getItem() instanceof BlockItem item)
                || !RuntimeBlocks.INSTANCE.isCarrier(item.getBlock())) return stack;
        var block = CarrierView.fallback(item.getBlock());
        var copy = stack.transmuteCopy(block);
        copy.set(DataComponents.ITEM_MODEL, block.asItem().getDefaultInstance().get(DataComponents.ITEM_MODEL));
        return copy;
    }
}
