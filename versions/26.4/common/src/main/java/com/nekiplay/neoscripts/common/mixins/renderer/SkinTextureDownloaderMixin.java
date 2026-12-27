package com.nekiplay.neoscripts.common.mixins.renderer;

import com.mojang.blaze3d.platform.NativeImage;
import com.nekiplay.neoscripts.client.features.lua.objects.misc.DownloadedSkins;
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import net.minecraft.core.ClientAsset;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

@Mixin(SkinTextureDownloader.class)
abstract class SkinTextureDownloaderMixin {
    @Inject(method = "registerTextureInManager", at = @At("HEAD"))
    private void neo$captureSkin(ClientAsset.Texture texture, NativeImage image,
                                 CallbackInfoReturnable<CompletableFuture<ClientAsset.Texture>> cir) {
        DownloadedSkins.capture(texture.texturePath(), image);
    }
}
