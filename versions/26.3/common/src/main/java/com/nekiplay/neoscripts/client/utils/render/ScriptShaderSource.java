package com.nekiplay.neoscripts.client.utils.render;

import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;

final class ScriptShaderSource implements ShaderSource {
    private final Map<String, String> stages;
    private final Map<Identifier, CachedIncludeSource> includes;

    ScriptShaderSource(Map<String, String> stages) {
        this.stages = stages;
        includes = ShaderManager.listAllIncludes(Minecraft.getInstance().getResourceManager());
    }

    @Override public String getShader(Identifier id, ShaderType type) {
        boolean vertex = type == ShaderType.VERTEX;
        if (id.getNamespace().equals("neoscripts")) return stages.get(vertex ? "vertex" : "fragment");
        var path = id.withPath("shaders/" + id.getPath() + (vertex ? ".vsh" : ".fsh"));
        try (var stream = Minecraft.getInstance().getResourceManager().open(path)) {
            return new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override public CachedIncludeSource getInclude(Identifier id) { return includes.get(id); }

    @Override public void close() { includes.values().forEach(CachedIncludeSource::close); }
}
