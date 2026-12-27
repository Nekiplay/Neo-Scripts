package com.nekiplay.neoscripts.client.events.api;

import java.lang.reflect.Array;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Minimal, loader-independent replacement for Fabric's {@code Event}.
 * Only the small surface used by this mod (register / invoker) is needed.
 */
public final class Event<T> {
    private final Class<T> type;
    private final EventFactory.ArrayFactory<T> factory;
    private final List<T> listeners = new CopyOnWriteArrayList<>();

    Event(Class<T> type, EventFactory.ArrayFactory<T> factory) {
        this.type = type;
        this.factory = factory;
    }

    public void register(T listener) {
        this.listeners.add(listener);
    }

    public T invoker() {
        int size = this.listeners.size();
        @SuppressWarnings("unchecked")
        T[] array = (T[]) Array.newInstance(this.type, size);
        for (int i = 0; i < size; i++) {
            array[i] = this.listeners.get(i);
        }
        return this.factory.create(array);
    }
}