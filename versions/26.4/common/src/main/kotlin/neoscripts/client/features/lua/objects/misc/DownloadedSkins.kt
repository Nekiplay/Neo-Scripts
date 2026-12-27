package com.nekiplay.neoscripts.client.features.lua.objects.misc

import com.mojang.blaze3d.platform.NativeImage
import net.minecraft.resources.Identifier
import java.util.WeakHashMap

/** The downloader keeps the identifier but closes the decoded image after upload. */
internal object DownloadedSkins {
    private val snapshots = WeakHashMap<Identifier, IntArray>()

    @JvmStatic
    fun capture(id: Identifier, image: NativeImage) {
        if (image.width != 64 || image.height != 64 || image.format() != NativeImage.Format.RGBA) return
        val argb = image.getPixels()
        synchronized(snapshots) {
            // Replace the weak key too when a skin is registered again.
            snapshots.remove(id)
            snapshots[id] = argb
        }
    }

    fun pixels(id: Identifier): TexturePixels? {
        val argb = synchronized(snapshots) { snapshots[id] } ?: return null
        return TexturePixels(64, 64) { x, y -> argb[y * 64 + x] }
    }
}
