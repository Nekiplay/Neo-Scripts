package com.nekiplay.neoscripts.common.network;

import io.netty.buffer.Unpooled;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.network.payload.FrozenRegistryPayload;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.RegistrySnapshot;

public final class RegistryView {
    private RegistryView() {}

    public static Packet<?> forConnection(Connection connection, Packet<?> packet) {
        if (!(packet instanceof ClientboundCustomPayloadPacket custom)
                || !(custom.payload() instanceof FrozenRegistryPayload registry)
                || connection == null || NetworkRegistry.hasChannel(connection, ConnectionProtocol.PLAY,
                    NeoLuaS2CPayload.Companion.getID())) return packet;
        var snapshot = registry.snapshot();
        if (snapshot.getIds().values().stream().noneMatch(CarrierView::isSlot)) return packet;
        // Never mutate the shared frozen snapshot. Preserve the IDs of all other mods.
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var ids = new java.util.LinkedHashMap<Integer, Identifier>(snapshot.getIds());
            ids.values().removeIf(CarrierView::isSlot);
            buf.writeVarInt(ids.size());
            ids.forEach((id, name) -> {
                buf.writeVarInt(id);
                buf.writeIdentifier(name);
            });
            buf.writeVarInt(snapshot.getAliases().size());
            snapshot.getAliases().forEach((alias, name) -> {
                buf.writeIdentifier(alias);
                buf.writeIdentifier(name);
            });
            return new ClientboundCustomPayloadPacket(new FrozenRegistryPayload(registry.registryName(),
                RegistrySnapshot.STREAM_CODEC.decode(buf)));
        } finally {
            buf.release();
        }
    }
}
