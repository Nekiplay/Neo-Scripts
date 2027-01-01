package com.nekiplay.neoscripts.common.mixins.renderer;

import com.nekiplay.neoscripts.client.features.lua.ClientHandRender;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class HandSwingMixin {
    // The first level() lookup follows the accepted swing, after cooldown and loader checks.
    // #if MC_26_2
    @Inject(method = "swing(Lnet/minecraft/world/InteractionHand;Z)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;level()Lnet/minecraft/world/level/Level;", ordinal = 0))
    private void neoscripts$startSwing(CallbackInfo ci) {
        if ((Object) this instanceof LocalPlayer player)
            ClientHandRender.start(player, player.swingingArm, null);
    }
    // #else
    //| @Inject(method = "swing(Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/item/component/SwingAnimation;Z)Z",
    //|         at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;level()Lnet/minecraft/world/level/Level;", ordinal = 0))
    //| private void neoscripts$startSwing(CallbackInfoReturnable<Boolean> ci) {
    //|     if ((Object) this instanceof LocalPlayer player) {
    //|         var swing = player.getCurrentSwing();
    //|         if (swing != null) ClientHandRender.start(player, swing.hand(), swing);
    //|     }
    //| }
    // #endif
}
