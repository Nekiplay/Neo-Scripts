package com.nekiplay.neoscripts.common.mixins.gui;

import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TooltipRenderUtil.class)
abstract class TooltipShaderMixin {
    @Inject(method = "extractTooltipBackground", at = @At("HEAD"))
    private static void neo$tooltip(GuiGraphicsExtractor gui, int x, int y, int width, int height,
                                    Identifier sprite, CallbackInfo ci) {
        var pose = gui.pose();
        // Vanilla adds three pixels of padding and a one-pixel frame.
        LuaPostEffects.tooltip((x - 4) * pose.m00() + pose.m20(), (y - 4) * pose.m11() + pose.m21(),
                (width + 8) * pose.m00(), (height + 8) * pose.m11());
    }
}
