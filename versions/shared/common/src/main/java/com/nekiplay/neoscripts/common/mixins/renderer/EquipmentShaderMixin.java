package com.nekiplay.neoscripts.common.mixins.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.ResourceKey;
import com.nekiplay.neoscripts.client.utils.render.WorldShaders;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.resources.model.EquipmentClientInfo.LayerType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(EquipmentLayerRenderer.class)
abstract class EquipmentShaderMixin {
    // Replace the base texture only. Trims and enchantment glint have their own passes.
    // Capture arguments from the full overload. A renderer replacing this call must
    // still be able to finish resource loading without the optional texture hook.
    @Redirect(method = "renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;"
            + "Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;"
            + "Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;"
            // #if MC_26_4
            //| + "Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;II)I",
            // #else
            + "Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;II)V",
            // #endif
            require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/rendertype/RenderTypes;armorCutoutNoCull(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/rendertype/RenderType;"))
    private RenderType neo$equipmentTexture(Identifier original, LayerType layer, ResourceKey<?> asset,
            Model<?> model, Object state, ItemStack stack, PoseStack pose, SubmitNodeCollector collector,
            int light, Identifier override, int outline, int order) {
        Identifier image = null;
        if (state instanceof AvatarRenderState && (layer == LayerType.HUMANOID
                || layer == LayerType.HUMANOID_LEGGINGS || layer == LayerType.HUMANOID_BABY)) {
            image = WorldShaders.equipmentImage("player_armor", stack, original);
        } else if (layer == LayerType.HORSE_BODY) {
            image = WorldShaders.equipmentImage("horse_armor", stack, original);
        } else if (layer.getSerializedName().endsWith("_saddle")) {
            image = WorldShaders.equipmentImage("saddle", stack, original);
        }
        return RenderTypes.armorCutoutNoCull(image == null ? original : image);
    }
}
