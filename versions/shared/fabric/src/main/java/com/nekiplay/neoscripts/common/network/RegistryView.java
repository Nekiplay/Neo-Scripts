package com.nekiplay.neoscripts.common.network;

import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// Fabric advertises configuration receivers before registry synchronization.
public record RegistryView() implements CustomPacketPayload {
    public static final RegistryView INSTANCE = new RegistryView();
    public static final Type<RegistryView> TYPE = new Type<>(Identifier.parse("neoscripts:runtime_slots_v2"));
    @Override public Type<RegistryView> type() { return TYPE; }

    public static Packet<?> forConnection(Connection connection, Packet<?> packet) {
        return packet; // Fabric filters the registry map before the sync task starts.
    }
}
