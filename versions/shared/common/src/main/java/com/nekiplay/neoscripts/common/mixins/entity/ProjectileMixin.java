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

@Mixin(net.minecraft.world.entity.projectile.Projectile.class)
public abstract class ProjectileMixin {
    @Inject(method = "onHit", at = @At("HEAD"))
    private void neoScripts$hit(net.minecraft.world.phys.HitResult hit, CallbackInfo ci) {
        var projectile = (net.minecraft.world.entity.projectile.Projectile)(Object)this;
        if (projectile.level().isClientSide() || !ServerHooks.listens("ProjectileHit")) return;
        var data = new LuaTable();
        data.set("entity", new LuaEntity(projectile));
        data.set("pos", new LuaVector3d(hit.getLocation()));
        if (projectile.getOwner() != null) data.set("shooter", new LuaEntity(projectile.getOwner()));
        if (hit instanceof net.minecraft.world.phys.EntityHitResult target) data.set("target", new LuaEntity(target.getEntity()));
        ServerHooks.fire("ProjectileHit", data);
    }
}
