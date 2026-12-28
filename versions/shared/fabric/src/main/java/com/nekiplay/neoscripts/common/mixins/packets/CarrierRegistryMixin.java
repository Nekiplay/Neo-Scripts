package com.nekiplay.neoscripts.common.mixins.packets;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.nekiplay.neoscripts.common.network.CarrierView;
import com.nekiplay.neoscripts.common.network.RegistryView;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import java.util.Map;

@Mixin(targets = "net.fabricmc.fabric.impl.registry.sync.RegistrySyncManager", remap = false)
public abstract class CarrierRegistryMixin {
    @ModifyExpressionValue(method = "configureClient", at = @At(value = "INVOKE",
        target = "Lnet/fabricmc/fabric/impl/registry/sync/RegistrySyncManager;createAndPopulateRegistryMap()Ljava/util/Map;"))
    private static Map<Identifier, Object2IntMap<Identifier>> neoScripts$filter(
            Map<Identifier, Object2IntMap<Identifier>> map, ServerConfigurationPacketListenerImpl listener) {
        if (map == null || ServerConfigurationNetworking.canSend(listener, RegistryView.TYPE)) return map;
        for (var key : java.util.List.of(Registries.BLOCK.identifier(), Registries.ITEM.identifier())) {
            var entries = map.get(key);
            if (entries != null && entries.keySet().removeIf(CarrierView::isSlot)
                    && entries.keySet().stream().allMatch(id -> id.getNamespace().equals("minecraft"))) {
                map.remove(key);
            }
        }
        return map.isEmpty() ? null : map;
    }
}
