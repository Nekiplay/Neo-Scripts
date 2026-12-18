package com.nekiplay.neoscripts.client.utils.aiming;

import net.minecraft.client.player.LocalPlayer;

import java.lang.ref.WeakReference;

/** Last movement rotation submitted for this player, independent of the restored camera. */
public record SentRotation(float yaw, float pitch) {
    private record Snapshot(WeakReference<LocalPlayer> player, SentRotation rotation) {}
    private static volatile Snapshot last;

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
