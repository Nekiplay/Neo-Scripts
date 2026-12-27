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

@Mixin(net.minecraft.world.item.BlockItem.class)
public abstract class PlacementMixin {
    @Inject(method = "placeBlock", at = @At("HEAD"), cancellable = true)
    private void neoScripts$place(net.minecraft.world.item.context.BlockPlaceContext ctx, net.minecraft.world.level.block.state.BlockState state, CallbackInfoReturnable<Boolean> ci) {
        if (!(ctx.getPlayer() instanceof ServerPlayer p) || !ServerHooks.listens("BlockPlace")) return;
        var data = ServerHooks.event(p);
        data.set("pos", new LuaVector3d(net.minecraft.world.phys.Vec3.atLowerCornerOf(ctx.getClickedPos())));
        data.set("block", net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
        if (!ServerHooks.fire("BlockPlace", data)) ci.setReturnValue(false);
    }
}
