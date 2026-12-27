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

@Mixin(net.minecraft.server.players.PlayerList.class)
public abstract class RespawnMixin {
    @Inject(method = "respawn", at = @At("RETURN"))
    private void neoScripts$respawn(CallbackInfoReturnable<ServerPlayer> ci) {
        ServerHooks.fire("PlayerRespawn", ServerHooks.event(ci.getReturnValue()));
    }
}
