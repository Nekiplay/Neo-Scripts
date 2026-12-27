package com.nekiplay.neoscripts.client.events.api;

/**
 * Loader-independent counterpart of Fabric's {@code EventFactory}.
 */
public final class EventFactory {
    private EventFactory() {
    }

    public static <T> Event<T> createArrayBacked(Class<T> type, ArrayFactory<T> factory) {
        return new Event<>(type, factory);
    }

    @FunctionalInterface
    public interface ArrayFactory<T> {
        T create(T[] listeners);
    }
}