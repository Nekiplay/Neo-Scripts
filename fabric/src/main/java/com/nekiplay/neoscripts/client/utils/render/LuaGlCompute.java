package com.nekiplay.neoscripts.client.utils.render;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.opengl.GlSampler;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.pipeline.RenderTarget;
import org.lwjgl.opengl.GL;
import static org.lwjgl.opengl.GL43C.*;

final class LuaGlCompute implements LuaComputePass {
    private final int program;

    LuaGlCompute(String source) {
        if (!GL.getCapabilities().OpenGL43) throw new IllegalArgumentException("Compute requires OpenGL 4.3");
        int shader = compile(GL_COMPUTE_SHADER, source);
        program = glCreateProgram();
        try {
            glAttachShader(program, shader);
            glLinkProgram(program);
            if (glGetProgrami(program, GL_LINK_STATUS) == 0) {
                String error = glGetProgramInfoLog(program);
                glDeleteProgram(program);
                throw new IllegalArgumentException(error);
            }
        } finally {
            glDeleteShader(shader);
        }
    }

    static int compile(int type, String source) {
        int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == 0) {
            String error = glGetShaderInfoLog(shader);
            glDeleteShader(shader);
            throw new IllegalArgumentException(error);
        }
        return shader;
    }

    @Override public void dispatch(RenderTarget input, RenderTarget output) {
        int previous = glGetInteger(GL_CURRENT_PROGRAM);
        int active = glGetInteger(GL_ACTIVE_TEXTURE);
        glActiveTexture(GL_TEXTURE0);
        int texture = glGetInteger(GL_TEXTURE_BINDING_2D);
        int sampler = glGetInteger(GL_SAMPLER_BINDING);
        int image = glGetIntegeri(GL_IMAGE_BINDING_NAME, 1);
        int level = glGetIntegeri(GL_IMAGE_BINDING_LEVEL, 1);
        boolean layered = glGetIntegeri(GL_IMAGE_BINDING_LAYERED, 1) != 0;
        int layer = glGetIntegeri(GL_IMAGE_BINDING_LAYER, 1);
        int access = glGetIntegeri(GL_IMAGE_BINDING_ACCESS, 1);
        int format = glGetIntegeri(GL_IMAGE_BINDING_FORMAT, 1);
        try {
            glUseProgram(program);
            glBindTexture(GL_TEXTURE_2D, ((GlTexture)input.getColorTexture()).glId());
            glBindSampler(0, ((GlSampler)RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST)).getId());
            glBindImageTexture(1, ((GlTexture)output.getColorTexture()).glId(), 0, false, 0, GL_WRITE_ONLY, GL_RGBA8);
            glMemoryBarrier(GL_SHADER_IMAGE_ACCESS_BARRIER_BIT | GL_TEXTURE_FETCH_BARRIER_BIT);
            glDispatchCompute((input.width+7)/8, (input.height+7)/8, 1);
            glMemoryBarrier(GL_ALL_BARRIER_BITS);
        } finally {
            glBindImageTexture(1, image, level, layered, layer, access, format);
            glBindSampler(0, sampler);
            glBindTexture(GL_TEXTURE_2D, texture);
            glActiveTexture(active);
            glUseProgram(previous);
        }
    }

    @Override public void close() { glDeleteProgram(program); }
}
