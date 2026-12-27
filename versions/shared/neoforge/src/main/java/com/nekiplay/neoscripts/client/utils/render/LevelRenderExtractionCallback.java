package com.nekiplay.neoscripts.client.utils.render;

import com.nekiplay.neoscripts.client.utils.render.primitive.PrimitiveCollector;
import com.nekiplay.neoscripts.client.events.api.Event;
import com.nekiplay.neoscripts.client.events.api.EventFactory;

public interface LevelRenderExtractionCallback {
    Event<LevelRenderExtractionCallback> EVENT = EventFactory.createArrayBacked(LevelRenderExtractionCallback.class, callbacks -> collector -> {
        for (LevelRenderExtractionCallback callback : callbacks) {
            callback.onExtract(collector);
        }
    });

    void onExtract(PrimitiveCollector collector);
}