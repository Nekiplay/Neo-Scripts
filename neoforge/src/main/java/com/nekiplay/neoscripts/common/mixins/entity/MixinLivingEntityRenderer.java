package com.nekiplay.neoscripts.common.mixins.entity;

import com.nekiplay.neoscripts.client.events.ExtractRenderStateEvent;
import com.nekiplay.neoscripts.client.events.main.EventBus;
import net.minecraft.client.model.EntityModel;
import com.nekiplay.neoscripts.client.utils.render.ShaderTarget;
import com.nekiplay.neoscripts.client.utils.render.WorldShaders;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public class MixinLivingEntityRenderer<T extends LivingEntity, S extends LivingEntityRenderState, M extends EntityModel<? super S>> {

    @Inject(method = "getRenderType", at = @At("RETURN"), cancellable = true)
    private void neo$shader(S state, boolean visible, boolean translucent, boolean glowing,
                            CallbackInfoReturnable<RenderType> ci) {
        if (!visible || ci.getReturnValue() == null) return;
        var id = WorldShaders.get(((ShaderTarget) state).neo$entityId());
        if (id == null) id = WorldShaders.get(state instanceof AvatarRenderState ? "players" : "mobs");
        if (id != null) ci.setReturnValue(RenderTypes.entityTranslucent(id));
    }

    @Unique
    private T lastEntity;

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V", at = @At("HEAD"))
    public void extractRenderStateHook(T livingEntity, S livingEntityRenderState, float f, CallbackInfo ci) {
        lastEntity = livingEntity;
        ((ShaderTarget) livingEntityRenderState).neo$setEntityId(livingEntity.getId());
        EventBus.INSTANCE.send(new ExtractRenderStateEvent(true, livingEntity, livingEntityRenderState, f));
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V", at = @At("TAIL"))
    public void extractRenderStatePostHook(T livingEntity, S livingEntityRenderState, float f, CallbackInfo ci) {
        EventBus.INSTANCE.send(new ExtractRenderStateEvent(false, livingEntity, livingEntityRenderState, f));
    }

}