package com.nekiplay.neoscripts.client.imgui.blaze3d;

record Scissor(int x, int y, int width, int height) {
    // ImGui uses the top left. Blaze3D scissors are measured from the bottom left.
    static Scissor clip(float minX, float minY, float maxX, float maxY, int width, int height) {
        if (!(maxX > minX && maxY > minY)) return null;
        int left = Math.max(0, (int) minX);
        int top = Math.max(0, (int) minY);
        int right = Math.min(width, (int) Math.ceil(maxX));
        int bottom = Math.min(height, (int) Math.ceil(maxY));
        if (right <= left || bottom <= top) return null;
        return new Scissor(left, height - bottom, right - left, bottom - top);
    }
}
