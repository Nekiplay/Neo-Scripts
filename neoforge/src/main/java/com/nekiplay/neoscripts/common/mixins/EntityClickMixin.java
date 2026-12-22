package com.nekiplay.neoscripts.common.mixins;

import com.nekiplay.neoscripts.client.features.lua.ClientEntityEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
public abstract class EntityClickMixin {
    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void neoScriptsAttack(Player player, Entity target, CallbackInfo ci) {
        EntityHitResult hit = Minecraft.getInstance().hitResult instanceof EntityHitResult result ? result : null;
        if (!ClientEntityEvents.allowClick(target, InteractionHand.MAIN_HAND, hit, true)) ci.cancel();
    }

    @Inject(method = "interact", at = @At("HEAD"), cancellable = true)
    private void neoScriptsUse(Player player, Entity target, EntityHitResult hit, InteractionHand hand,
                               CallbackInfoReturnable<InteractionResult> cir) {
        if (!ClientEntityEvents.allowClick(target, hand, hit, false)) cir.setReturnValue(InteractionResult.FAIL);
    }
}
