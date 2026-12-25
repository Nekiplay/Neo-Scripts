package com.nekiplay.neoscripts.common.mixins.renderer;

import com.nekiplay.neoscripts.client.utils.render.WorldShaders;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects;
import net.minecraft.client.renderer.SubmitNodeCollection;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.world.item.ItemDisplayContext;

@Mixin(SubmitNodeCollection.class)
abstract class ItemShaderMixin {
    @Inject(method = "submitItem", at = @At("HEAD"), order = 900)
    private void neo$handMask(PoseStack pose, ItemDisplayContext context, int light, int overlay,
                              int outline, int[] tints, List<BakedQuad> quads,
                              ItemStackRenderState.FoilType foil, CallbackInfo ci) {
        LuaPostEffects.captureHand(context, pose, quads);
    }

    @ModifyVariable(method = "submitItem", at = @At("HEAD"), argsOnly = true)
    private List<BakedQuad> neo$item(List<BakedQuad> quads, PoseStack pose, ItemDisplayContext context) {
        if (context == ItemDisplayContext.GUI) return quads;
        Identifier id = switch (context) {
            case GROUND -> WorldShaders.get("ground");
            case FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND,
                 THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> WorldShaders.get("held");
            default -> null;
        };
        if (id == null) id = WorldShaders.get("items");
        if (id == null) return quads;
        var type = RenderTypes.entityTranslucent(id);
        return quads.stream().map(q -> neo$map(q, type)).toList();
    }

    @Unique
    private static BakedQuad neo$map(BakedQuad q, RenderType type) {
        var m = q.materialInfo();
        var material = new BakedQuad.MaterialInfo(m.sprite(), m.layer(), type, -1, m.shade(), m.lightEmission());
        return new BakedQuad(q.position0(), q.position1(), q.position2(), q.position3(),
                neo$uv(q, 0), neo$uv(q, 1), neo$uv(q, 2), neo$uv(q, 3), q.direction(), material);
    }

    @Unique
    private static long neo$uv(BakedQuad q, int index) {
        var sprite = q.materialInfo().sprite();
        long uv = q.packedUV(index);
        return UVPair.pack((UVPair.unpackU(uv) - sprite.getU0()) / (sprite.getU1() - sprite.getU0()),
                (UVPair.unpackV(uv) - sprite.getV0()) / (sprite.getV1() - sprite.getV0()));
    }
}
