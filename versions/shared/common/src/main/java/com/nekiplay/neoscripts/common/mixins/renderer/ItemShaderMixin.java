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
// #if MC_26_2
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
// #else
//| import net.minecraft.client.resources.model.geometry.ItemQuads;
//| import net.minecraft.client.renderer.texture.UvMapping;
// #endif
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.world.item.ItemDisplayContext;

@Mixin(SubmitNodeCollection.class)
abstract class ItemShaderMixin {
    @Inject(method = "submitItem", at = @At("HEAD"), order = 900)
    private void neo$handMask(PoseStack pose, ItemDisplayContext context, int light, int overlay,
                              // #if MC_26_2
                              int outline, int[] tints, List<BakedQuad> quads,
                              // #else
                              //| int outline, int[] tints, ItemQuads quads,
                              // #endif
                              ItemStackRenderState.FoilType foil, CallbackInfo ci) {
        // #if MC_26_2
        LuaPostEffects.captureHand(context, pose, quads);
        // #else
        //| LuaPostEffects.captureHand(context, pose, quads.all());
        // #endif
    }

    @ModifyVariable(method = "submitItem", at = @At("HEAD"), argsOnly = true)
    // #if MC_26_2
    private List<BakedQuad> neo$item(List<BakedQuad> quads, PoseStack pose, ItemDisplayContext context) {
    // #else
    //| private ItemQuads neo$item(ItemQuads quads, PoseStack pose, ItemDisplayContext context) {
    // #endif
        if (context == ItemDisplayContext.GUI) return quads;
        Identifier id = switch (context) {
            case GROUND -> WorldShaders.get("ground");
            case FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND -> WorldShaders.get("held");
            case THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> {
                Identifier thirdPerson = WorldShaders.get("third_person_held");
                yield thirdPerson != null ? thirdPerson : WorldShaders.get("held");
            }
            default -> null;
        };
        if (id == null) id = WorldShaders.get("items");
        if (id == null) return quads;
        var type = RenderTypes.entityTranslucent(id);
        // #if MC_26_2
        return quads.stream().map(q -> neo$map(q, type)).toList();
        // #else
        //| return ItemQuads.split(quads.all().stream().map(q -> neo$map(q, type)).toList());
        // #endif
    }

    // Capture the original texture and UV mapping before the shader overrides them.
    @Inject(method = "submitModel", at = @At("HEAD"), order = 900)
    private <S> void neo$captureSpecial(Model<? super S> model, S state, PoseStack pose, RenderType type,
                                       // #if MC_26_2
                                       int light, int overlay, int color, TextureAtlasSprite sprite,
                                       // #else
                                       //| int light, int overlay, int color, UvMapping sprite,
                                       // #endif
                                       // #if MC_26_2
                                       int outline, ModelFeatureRenderer.CrumblingOverlay breaking, CallbackInfo ci) {
                                       // #else
                                       //| int outline, CallbackInfo ci) {
                                       // #endif
        LuaPostEffects.captureSpecialHandModel(model, state, pose, type, sprite, light, overlay);
    }

    @ModifyVariable(method = "submitModel", at = @At("HEAD"), argsOnly = true)
    private RenderType neo$specialHead(RenderType original) {
        Identifier image = WorldShaders.specialItemImage();
        return image == null ? original : RenderTypes.entityTranslucent(image);
    }

    @ModifyVariable(method = "submitModel", at = @At("HEAD"), argsOnly = true)
    // #if MC_26_2
    private TextureAtlasSprite neo$specialSprite(TextureAtlasSprite sprite) {
    // #else
    //| private UvMapping neo$specialSprite(UvMapping sprite) {
    // #endif
        return WorldShaders.specialItemImage() == null ? sprite : null;
    }

    @ModifyVariable(method = "submitCustomGeometry", at = @At("HEAD"), argsOnly = true)
    private RenderType neo$mapPlane(RenderType original) {
        Identifier image = WorldShaders.consumeMapPlane();
        return image == null ? original : RenderTypes.entityTranslucent(image);
    }

    @Unique
    @SuppressWarnings("deprecation") // NeoForge also exposes loader-specific overloads.
    private static BakedQuad neo$map(BakedQuad q, RenderType type) {
        var m = q.materialInfo();
        // #if MC_26_2
        var material = new BakedQuad.MaterialInfo(m.sprite(), m.layer(), type, -1, m.shade(), m.lightEmission());
        // #else
        //| var material = new BakedQuad.MaterialInfo(m.sprite(), m.layer(), type, m.itemGlintRenderType(), m.itemGlintSpecialRenderType(), -1, m.shadeDirectionOverride(), m.lightEmission());
        // #endif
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
