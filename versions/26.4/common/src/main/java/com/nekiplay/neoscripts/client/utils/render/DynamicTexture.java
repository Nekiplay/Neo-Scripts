package com.nekiplay.neoscripts.client.utils.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

import java.util.function.Supplier;

/** A script-owned image or render surface, kept across resource reloads. */
public class DynamicTexture implements TextureHandle, AutoCloseable {
    private final NativeImage pixels;
    private final TextureResources resources;

    public DynamicTexture(Supplier<String> name, NativeImage pixels) {
        this.pixels = pixels;
        this.resources = TextureResources.from2dImage(name, pixels);
    }

    protected DynamicTexture(TextureResources resources) {
        this.pixels = null;
        this.resources = resources;
    }

    protected static TextureResources surfaceResources(int width, int height) {
        var device = RenderSystem.getDevice();
        var texture = device.createTexture(() -> "Lua shader surface",
                com.mojang.renderpearl.api.textures.GpuTexture.USAGE_TEXTURE_BINDING |
                com.mojang.renderpearl.api.textures.GpuTexture.USAGE_RENDER_ATTACHMENT,
                com.mojang.renderpearl.api.GpuFormat.RGBA8_UNORM, width, height, 1, 1);
        return new TextureResources(texture, device.createTextureView(texture),
                RenderSystem.getSamplerCache().getClampToEdge(com.mojang.renderpearl.api.textures.FilterMode.NEAREST));
    }

    public NativeImage getPixels() { return pixels; }
    public GpuTextureView textureView() { return resources.textureView(); }
    public GpuSampler sampler() { return resources.sampler(); }

    public void upload() {
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        pixels.writeToGpuTexture(encoder, resources.texture());
        encoder.submit();
    }

    public void register(TextureManager manager, Identifier id) {
        manager.registerProvider(id, new ExternalTextureProvider(this, resources::dumpContents) {
            @Override
            public void releaseTexture(TextureHandle handle) {
                if (manager.getTexture(id) != handle) DynamicTexture.this.close();
            }
        });
    }

    @Override
    public void close() {
        resources.close();
        if (pixels != null) pixels.close();
    }
}
