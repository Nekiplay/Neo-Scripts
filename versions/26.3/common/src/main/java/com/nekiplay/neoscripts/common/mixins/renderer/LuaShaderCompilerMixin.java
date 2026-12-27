package com.nekiplay.neoscripts.common.mixins.renderer;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.renderpearl.frontend.shaders.GlslCompiler;
import org.lwjgl.util.shaderc.Shaderc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GlslCompiler.class)
abstract class LuaShaderCompilerMixin {
    @ModifyExpressionValue(method = "compileToSpv", at = @At(value = "INVOKE",
            target = "Lcom/mojang/renderpearl/frontend/shaders/GlslCompiler;createBaseShaderOptions()J"))
    private long neoScripts$mapLocations(long options, String name) {
        // Legacy GLSL 330 scripts omit locations, which SPIR-V requires even on OpenGL.
        if (name.startsWith("neoscripts:post/lua_")) {
            Shaderc.shaderc_compile_options_set_auto_map_locations(options, true);
        }
        return options;
    }
}
