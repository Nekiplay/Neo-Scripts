package com.nekiplay.neoscripts.common.mixins.entity;

import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity;
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaVector3d;
import com.nekiplay.neoscripts.server.features.lua.ServerHooks;
import net.minecraft.server.level.ServerPlayer;
import org.luaj.vm2.LuaTable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(net.minecraft.world.entity.item.ItemEntity.class)
public abstract class PickupMixin {
    @Inject(method = "playerTouch", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;add(Lnet/minecraft/world/item/ItemStack;)Z"), cancellable = true)
    private void neoScripts$pickup(net.minecraft.world.entity.player.Player player, CallbackInfo ci) {
        if (!(player instanceof ServerPlayer p) || !ServerHooks.listens("PlayerPickupItem")) return;
        var entity = (net.minecraft.world.entity.item.ItemEntity)(Object)this;
        var data = ServerHooks.event(p);
        data.set("entity", new LuaEntity(entity));
        data.set("item", new com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaItemStack(entity.getItem().copy()));
        if (!ServerHooks.fire("PlayerPickupItem", data)) ci.cancel();
    }
}
