package com.nekiplay.neoscripts.common.mixins.renderer;

import com.nekiplay.neoscripts.client.utils.render.WorldShaders;
import net.minecraft.resources.Identifier;
import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.client.renderer.entity.player.AvatarRenderer.class)
abstract class HandShaderMixin {
    @Inject(method = "renderHand", at = @At("TAIL"))
    private void neo$captureArm(PoseStack pose, SubmitNodeCollector collector, int light,
                                Identifier skin, ModelPart arm, boolean sleeve, CallbackInfo ci) {
        LuaPostEffects.captureArm(pose, arm, skin, light);
    }

    @ModifyVariable(method = "renderHand", at = @At("HEAD"), argsOnly = true)
    private Identifier neo$hand(Identifier original) {
        var id = WorldShaders.get("hands");
        return id == null ? original : id;
    }
}
