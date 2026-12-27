package com.nekiplay.neoscripts.common.mixins.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nekiplay.neoscripts.client.utils.render.SkinRelief;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;

@Mixin(ModelPart.class)
abstract class ModelPartReliefMixin implements SkinRelief.Layer {
    @Shadow @Final private List<ModelPart.Cube> cubes;
    @Unique private SkinRelief neo$mesh;
    @Unique private float neo$inflation;

    public void neo$relief(SkinRelief relief, float inflation) {
        neo$mesh = ((ModelPart)(Object)this).visible ? relief : null;
        neo$inflation = inflation;
    }

    @Inject(method = "compile", at = @At("HEAD"), cancellable = true)
    private void neo$drawRelief(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int color, CallbackInfo ci) {
        var mesh = neo$mesh;
        if (mesh == null) return;
        neo$mesh = null;
        for (var cube : cubes) mesh.draw(cube, neo$inflation, pose, out, light, overlay, color);
        ci.cancel();
    }
}
