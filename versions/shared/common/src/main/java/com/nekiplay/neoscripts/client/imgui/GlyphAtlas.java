package com.nekiplay.neoscripts.client.imgui;

import imgui.ImDrawData;
import imgui.ImFont;
import imgui.ImGui;
import imgui.internal.ImGuiContext;

import java.util.ArrayList;
import java.util.List;

/** A second draw list sharing the script's font atlas, without advancing its input or frame state. */
public final class GlyphAtlas implements AutoCloseable {
    public static final int WIDTH = 2048, HEIGHT = 512;
    private record Label(ImFont font, int size, String text, int x, int y, int width, int height, int margin) {}
    private final List<Label> labels = new ArrayList<>();
    private ImGuiContext context;
    private int x, y, rowHeight;

    public record Slot(int left, int top, int width, int height) {
        public int bottom() { return HEIGHT - top - height; }
    }

    public Slot add(ImFont font, int size, String text, int width, int height, int margin) {
        if (width <= 0 || height <= 0 || margin < 0 || margin > HEIGHT / 2
                || width > WIDTH - 2 * margin || height > HEIGHT - 2 * margin)
            throw new IllegalArgumentException("Text exceeds the ImGui shader atlas size");
        int w = width + 2 * margin, h = height + 2 * margin;
        boolean wrap = x + w > WIDTH;
        int top = wrap ? y + rowHeight : y;
        if (top + h > HEIGHT) throw new IllegalArgumentException("ImGui shader atlas full for this frame");
        if (wrap) {
            x = rowHeight = 0;
            y = top;
        }
        var slot = new Slot(x, y, w, h);
        // imgui-java reuses the wrapper returned by getFont() across calls.
        labels.add(new Label(new ImFont(font.ptr), size, text, x, y, w, h, margin));
        x += w;
        rowHeight = Math.max(rowHeight, h);
        return slot;
    }

    public ImDrawData draw() {
        var previous = ImGui.getCurrentContext();
        try {
            if (context == null) context = ImGui.createContext(ImGui.getIO().getFonts());
            ImGui.setCurrentContext(context);
            var io = ImGui.getIO();
            io.setIniFilename(null);
            io.setDisplaySize(WIDTH, HEIGHT);
            ImGui.newFrame();
            var list = ImGui.getBackgroundDrawList();
            for (var label : labels) {
                list.pushClipRect(label.x, label.y, label.x + label.width, label.y + label.height);
                list.addText(label.font, label.size, label.x + label.margin, label.y + label.margin, -1, label.text);
                list.popClipRect();
            }
            ImGui.render();
            return new ImDrawData(ImGui.getDrawData().ptr);
        } finally {
            ImGui.setCurrentContext(previous);
        }
    }

    public void clear() {
        labels.clear();
        x = y = rowHeight = 0;
    }

    @Override public void close() {
        clear();
        if (context != null) ImGui.destroyContext(context);
        context = null;
    }
}
