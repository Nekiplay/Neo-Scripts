package com.nekiplay.neoscripts

import com.nekiplay.neoscripts.common.network.NeoNetwork
import com.nekiplay.neoscripts.common.util.NeoPlatform
import net.minecraft.core.registries.Registries
import net.neoforged.bus.api.IEventBus
import net.neoforged.neoforge.registries.RegisterEvent
import net.neoforged.fml.common.Mod
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent

@Mod(ServerMain.MOD_ID)
class NeoScriptsMod(modEventBus: IEventBus) {
    init {
        NeoNetwork.register(modEventBus)
        ServerMain.onInitialize()
        // All vanilla registries are writable here. Run each Lua file only once,
        // starting with blocks so a script can also create their items and menus.
        modEventBus.addListener { event: RegisterEvent ->
            if (event.registryKey == Registries.BLOCK) ServerMain.registerStartupContent()
        }

        // Client-only initialisation must not touch Minecraft during mod construction:
        // the client instance does not exist yet. FML fires this event later on the
        // mod event bus, when the client is ready.
        if (NeoPlatform.isClient) {
            modEventBus.addListener { event: FMLClientSetupEvent ->
                ClientMain.onInitializeClient()
            }
        }
    }
}