package com.nekiplay.neoscripts.client.utils.render;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

public class SkyblockerVertexFormats {
    // 26.2 made the element formats private; use the public GpuFormat values
    // instead of DefaultVertexFormat.POSITION_FORMAT / NORMAL_FORMAT.
    public static final VertexFormat POSITION_NORMAL = VertexFormat.builder(0)
            .addAttribute(DefaultVertexFormat.POSITION_SEMANTIC_NAME, GpuFormat.RGB32_FLOAT)
            .addAttribute(DefaultVertexFormat.NORMAL_SEMANTIC_NAME, GpuFormat.RGB32_FLOAT)
            .build();
}