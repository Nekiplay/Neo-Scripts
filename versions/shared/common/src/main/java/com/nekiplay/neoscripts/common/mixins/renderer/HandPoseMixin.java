package com.nekiplay.neoscripts.common.mixins.renderer;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nekiplay.neoscripts.client.features.lua.ClientHandRender;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

// #if MC_26_2
@Mixin(net.minecraft.client.renderer.ItemInHandRenderer.class)
// #else
//| @Mixin(net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer.class)
// #endif
abstract class HandPoseMixin {
    // Keep an extended swing visible without writing to the shared avatar render state.
    // #if MC_26_3
    //| @Unique private LivingEntity.SwingDescription neoscripts$extendedSwing;
    //| @ModifyExpressionValue(
    //|     method = {"submitArmWithItem"
    // #endif
    // #if MC_26_4
    //|         , "submitPlayerArm", "submitOneHandedMap", "submitTwoHandedMap"
    // #endif
    // #if MC_26_3
    //|     },
    //|     at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;currentSwing:Lnet/minecraft/world/entity/LivingEntity$SwingDescription;"))
    //| private LivingEntity.SwingDescription neoscripts$visualSwing(LivingEntity.SwingDescription original) {
    //|     return neoscripts$extendedSwing != null ? neoscripts$extendedSwing : original;
    //| }
    // #endif

    @WrapMethod(method = "submitArmWithItem")
    private void neoscripts$hand(
            // #if MC_26_2
            net.minecraft.client.player.AbstractClientPlayer player,
            // #else
            //| net.minecraft.client.renderer.state.level.PlayerRenderState player,
            //| net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState hands,
            // #endif
            float partialTick, float pitch, InteractionHand hand, float swing, ItemStack stack,
            float equip, PoseStack pose, SubmitNodeCollector collector, int light, Operation<Void> original) {
        var edit = ClientHandRender.prepare(hand, stack, partialTick, swing, equip);
        // #if MC_26_3
        //| var previous = neoscripts$extendedSwing;
        //| neoscripts$extendedSwing = edit == null ? null : (LivingEntity.SwingDescription) edit.getDescription();
        // #endif
        if (edit != null) pose.pushPose();
        try {
            if (edit != null) {
                if (!edit.getVisible()) return;
                pose.mulPose(edit.getMatrix());
                swing = edit.getSwing();
                equip = edit.getEquip();
            }
            // #if MC_26_2
            original.call(player, partialTick, pitch, hand, swing, stack, equip, pose, collector, light);
            // #else
            //| original.call(player, hands, partialTick, pitch, hand, swing, stack, equip, pose, collector, light);
            // #endif
        } finally {
            // #if MC_26_3
            //| neoscripts$extendedSwing = previous;
            // #endif
            if (edit != null) pose.popPose();
        }
    }
}
