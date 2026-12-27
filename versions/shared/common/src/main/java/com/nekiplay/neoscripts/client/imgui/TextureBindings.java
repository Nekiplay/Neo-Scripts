package com.nekiplay.neoscripts.client.imgui;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Handles mapping textures to longs so they can be passed around in imgui
 * @author Igrium
 */
public enum TextureBindings {
    INSTANCE;

    /**
     * Contains a texture view and a "canonical" sampler
     *
     * @param textureView Texture view to use
     * @param sampler     Sampler to use
     */
    public record TexEntry(GpuTextureView textureView, GpuSampler sampler) {
        boolean closed() {
            return textureView.isClosed() || textureView.texture().isClosed();
        }
    }

    /**
     * Store separately so we don't have to allocate a record each time it's used
     */
    private final Map<GpuSampler, Object2LongMap<GpuTextureView>> tex2Id = new HashMap<>();

    private final Long2ObjectMap<TexEntry> id2Tex = new Long2ObjectOpenHashMap<>();

    private long nextTextureId = 2; // ImGui reserves 1 for font texture

    /**
     * Get (or create) a long ID for use in imgui
     * @param texture Texture to use
     * @param sampler Sampler to use
     * @return The ID
     */
    public long textureId(@NonNull GpuTextureView texture, @NonNull GpuSampler sampler) {
        if (texture.isClosed() || texture.texture().isClosed()) return 0;
        if (texture.texture() instanceof GlTexture gl) {
            return gl.glId();
        }

        RenderSystem.assertOnRenderThread();
        var map = tex2Id.computeIfAbsent(sampler, _ -> new Object2LongOpenHashMap<>());

        // Don't use computeIfAbsent so capturing lambda doesn't allocate
        long texId = map.getOrDefault(texture, -1);
        if (texId < 0) {
            texId = nextTextureId++;
            map.put(texture, texId);
            id2Tex.put(texId, new TexEntry(texture, sampler));
        }
        return texId;
    }

    /**
     * Get the texture for a given ID
     * @param id ID to use
     * @return The texture that ID belongs to
     */
    public @Nullable TexEntry getTexture(long id) {
        TexEntry entry = id2Tex.get(id);
        return entry == null || entry.closed() ? null : entry;
    }

    /**
     * Dispose of all stale texture registrations
     */
    public void clearStale() {
        RenderSystem.assertOnRenderThread();
        var iter = id2Tex.long2ObjectEntrySet().iterator();
        while (iter.hasNext()) {
            var entry = iter.next();
            TexEntry texEntry = entry.getValue();
            //noinspection resource
            if (texEntry.closed()) {
                var map = tex2Id.get(texEntry.sampler());
                if (map != null) {
                    map.removeLong(texEntry.textureView());
                }
                iter.remove();
            }
        }

        tex2Id.entrySet().removeIf(entry -> entry.getValue().isEmpty());
    }
}
