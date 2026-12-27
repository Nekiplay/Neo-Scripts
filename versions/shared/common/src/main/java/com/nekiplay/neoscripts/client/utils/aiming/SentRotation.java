package com.nekiplay.neoscripts.client.utils.aiming;

import net.minecraft.client.player.LocalPlayer;

import java.lang.ref.WeakReference;

/** Last movement rotation submitted for this player, independent of the restored camera. */
public record SentRotation(float yaw, float pitch) {
    private record Snapshot(WeakReference<LocalPlayer> player, SentRotation rotation) {}
    private static volatile Snapshot last;
    private static final double ANGLE_EPSILON = 1.0e-4;

    /** Resolve both axes against one outgoing snapshot. A null result means no rotation change. */
    public SentRotation correction(float packetYaw, float packetPitch, boolean relativeYaw, boolean relativePitch) {
        double yawDelta = relativeYaw ? packetYaw : (double) packetYaw - yaw;
        double pitchDelta = relativePitch ? packetPitch : (double) packetPitch - pitch;
        if (Math.abs(Math.IEEEremainder(yawDelta, 360.0)) <= ANGLE_EPSILON
                && Math.abs(pitchDelta) <= ANGLE_EPSILON) {
            return null;
        }
        return new SentRotation(relativeYaw ? yaw + packetYaw : packetYaw,
                relativePitch ? pitch + packetPitch : packetPitch);
    }

    public static void record(LocalPlayer player, float yaw, float pitch) {
        if (Float.isFinite(yaw) && Float.isFinite(pitch)) {
            last = new Snapshot(new WeakReference<>(player), new SentRotation(yaw, pitch));
        }
    }

    public static SentRotation current(LocalPlayer player) {
        Snapshot snapshot = last;
        if (snapshot != null && snapshot.player.get() == player) {
            return snapshot.rotation;
        }
        return new SentRotation(player.getYRot(), player.getXRot());
    }
}
