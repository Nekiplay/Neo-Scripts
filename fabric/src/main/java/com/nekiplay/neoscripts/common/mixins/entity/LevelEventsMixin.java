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

@Mixin(net.minecraft.server.level.ServerLevel.class)
public abstract class LevelEventsMixin {
    @Inject(method = "addEntity", at = @At("RETURN"))
    private void neoScripts$spawn(net.minecraft.world.entity.Entity entity, CallbackInfoReturnable<Boolean> ci) {
        if (!ci.getReturnValue() || !ServerHooks.listens("EntitySpawn")) return;
        var data = new LuaTable();
        data.set("entity", new LuaEntity(entity));
        ServerHooks.fire("EntitySpawn", data);
    }

    @WrapMethod(method = "explode")
    private void neoScripts$explode(net.minecraft.world.entity.Entity source, net.minecraft.world.damagesource.DamageSource damage,
            net.minecraft.world.level.ExplosionDamageCalculator calculator, double x, double y, double z, float radius,
            boolean fire, net.minecraft.world.level.Level.ExplosionInteraction interaction,
            net.minecraft.core.particles.ParticleOptions small, net.minecraft.core.particles.ParticleOptions large,
            net.minecraft.util.random.WeightedList<?> debris, net.minecraft.core.Holder<?> sound, Operation<Void> original) {
        var data = new LuaTable();
        data.set("pos", new LuaVector3d(new net.minecraft.world.phys.Vec3(x, y, z)));
        data.set("radius", org.luaj.vm2.LuaValue.valueOf(radius));
        if (source != null) data.set("entity", new LuaEntity(source));
        if (!ServerHooks.fire("Explosion", data)) return;
        float value = data.get("radius").isnumber() ? data.get("radius").tofloat() : radius;
        if (!Float.isFinite(value) || value < 0) value = radius;
        original.call(source, damage, calculator, x, y, z, value, fire, interaction, small, large, debris, sound);
    }
}
