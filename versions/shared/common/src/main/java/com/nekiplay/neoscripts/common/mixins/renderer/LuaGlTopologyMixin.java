package com.nekiplay.neoscripts.common.mixins.renderer;

import com.nekiplay.neoscripts.client.utils.render.LuaNativeStages;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.opengl.GlConst;

@Mixin(GlConst.class)
abstract class LuaGlTopologyMixin {
    @ModifyReturnValue(method = "toGl(Lcom/mojang/blaze3d/PrimitiveTopology;)I", at = @At("RETURN"))
    private static int neo$patches(int mode) { return LuaNativeStages.topology(mode); }
}
