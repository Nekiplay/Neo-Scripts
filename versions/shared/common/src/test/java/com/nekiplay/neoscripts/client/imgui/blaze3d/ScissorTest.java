package com.nekiplay.neoscripts.client.imgui.blaze3d;

import java.util.Objects;

public class ScissorTest {
    private static void check(Scissor expected, Scissor actual) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("Expected " + expected + ", got " + actual);
        }
    }

    public static void main(String[] args) {
        // The window shrank between ImGui layout and rendering.
        check(new Scissor(0, 0, 941, 508), Scissor.clip(0, 0, 1920, 1080, 941, 508));
        check(new Scissor(10, 458, 30, 40), Scissor.clip(10, 10, 40, 50, 941, 508));
        check(new Scissor(0, 488, 5, 20), Scissor.clip(-20, -40, 5, 20, 941, 508));
        check(new Scissor(930, 0, 11, 8), Scissor.clip(930, 500, 1010, 610, 941, 508));
        check(null, Scissor.clip(-20, -20, -5, -5, 941, 508));
        check(null, Scissor.clip(941, 20, 950, 30, 941, 508));
        check(null, Scissor.clip(0, 0, 30, 10, 0, 0));
        check(null, Scissor.clip(12, 4, 12, 60, 941, 508));
        check(null, Scissor.clip(10, 10, 9, 15, 941, 508));
        check(new Scissor(10, 496, 2, 2), Scissor.clip(10.3f, 10.1f, 11.2f, 11.8f, 941, 508));
    }
}
