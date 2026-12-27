package com.nekiplay.neoscripts.common.mixins.entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
@Mixin(LivingEntity.class)
public abstract class MixinLivingEntity extends MixinEntity {}
