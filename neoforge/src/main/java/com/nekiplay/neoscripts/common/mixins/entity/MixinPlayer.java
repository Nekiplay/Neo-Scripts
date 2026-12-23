package com.nekiplay.neoscripts.common.mixins.entity;

import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;


@Mixin(Player.class)
public abstract class MixinPlayer  {
    @Unique
    private final Player me = (Player) ((Object) this);


    @Inject(method = "dropEquipment", at = @At("HEAD"), cancellable = true)
    private void neoScripts$keepInventory(net.minecraft.server.level.ServerLevel level, CallbackInfo ci) {
        if ((Object)this instanceof net.minecraft.server.level.ServerPlayer player &&
                com.nekiplay.neoscripts.server.features.lua.ServerHooks.keepItems(player)) ci.cancel();
    }

}
