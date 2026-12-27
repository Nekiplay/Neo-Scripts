package com.nekiplay.neoscripts.common.util

import net.neoforged.fml.ModList
import net.neoforged.fml.loading.FMLEnvironment
import net.neoforged.fml.loading.FMLPaths
import java.nio.file.Path

/**
 * Small loader abstraction used by the code that used to call FabricLoader.
 * Keeping these lookups in one place makes the difference between loaders
 * obvious and avoids leaking loader classes into shared code.
 */
object NeoPlatform {
    @JvmStatic
    val gameDir: Path
        get() = FMLPaths.GAMEDIR.get()

    @JvmStatic
    val configDir: Path
        get() = FMLPaths.CONFIGDIR.get()

    @JvmStatic
    val isClient: Boolean
        get() = FMLEnvironment.getDist().isClient

    @JvmStatic
    val isDevelopmentEnvironment: Boolean
        get() = !FMLEnvironment.isProduction()

    @JvmStatic
    fun isModLoaded(modId: String): Boolean = ModList.get().isLoaded(modId)

    @JvmStatic
    fun modVersion(modId: String): String =
        ModList.get().getModContainerById(modId)
            .map { it.modInfo.version.toString() }
            .orElse("unknown")
}