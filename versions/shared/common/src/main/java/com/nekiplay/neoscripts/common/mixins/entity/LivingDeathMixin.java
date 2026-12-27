package com.nekiplay.neoscripts.common.mixins.entity;

import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity;
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaVector3d;
import com.nekiplay.neoscripts.server.features.lua.ServerHooks;
import net.minecraft.server.level.ServerPlayer;
import org.luaj.vm2.LuaTable;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(net.minecraft.world.entity.LivingEntity.class)
public abstract class LivingDeathMixin {
    @WrapMethod(method = "hurtServer")
    private boolean neoScripts$damage(net.minecraft.server.level.ServerLevel level,
            net.minecraft.world.damagesource.DamageSource source, float amount, Operation<Boolean> original) {
        var entity = (net.minecraft.world.entity.LivingEntity)(Object)this;
        float adjusted = ServerHooks.damage(entity, source, amount);
        return adjusted >= 0f && original.call(level, source, adjusted);
    }

    @Inject(method = "handleDamageEvent", at = @At("HEAD"), cancellable = true)
    private void neoScripts$clientDamage(net.minecraft.world.damagesource.DamageSource source, CallbackInfo ci) {
        var entity = (net.minecraft.world.entity.LivingEntity)(Object)this;
        if (entity.level().isClientSide() && !com.nekiplay.neoscripts.client.features.lua.ClientClose.damage(entity, source)) ci.cancel();
    }

    @Inject(method = "die", at = @At("HEAD"))
    private void neoScripts$die(net.minecraft.world.damagesource.DamageSource source, CallbackInfo ci) {
        var entity = (net.minecraft.world.entity.LivingEntity)(Object)this;
        if (entity.level().isClientSide() || !ServerHooks.listens("EntityDeath")) return;
        var data = new LuaTable();
        data.set("entity", new LuaEntity(entity));
        data.set("source", source.getMsgId());
        if (source.getEntity() != null) data.set("killer", new LuaEntity(source.getEntity()));
        ServerHooks.fire("EntityDeath", data);
    }
}
