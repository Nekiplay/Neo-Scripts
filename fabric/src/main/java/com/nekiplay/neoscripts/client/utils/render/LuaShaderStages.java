package com.nekiplay.neoscripts.client.utils.render;

import org.luaj.vm2.LuaValue;
import java.io.IOException;
import java.util.*;

record LuaShaderStages(String target, Map<String, String> stages, List<String> samplers) {
    static LuaShaderStages read(String target, LuaValue value, List<String> samplers) throws IOException {
        if (!value.istable())
            return new LuaShaderStages(target, Map.of("fragment", LuaPostEffects.source(value.checkjstring())), samplers);
        var result = new LinkedHashMap<String, String>();
        for (LuaValue field : value.checktable().keys()) {
            String name = switch (field.checkjstring()) {
                case "vertex", "vert", "vs", "vsh" -> "vertex";
                case "fragment", "frag", "fs", "fsh", "pixel" -> "fragment";
                case "geometry", "geom", "gs", "gsh" -> "geometry";
                case "tess_control", "tesc", "tcs" -> "tess_control";
                case "tess_evaluation", "tese", "tes" -> "tess_evaluation";
                case "compute", "comp", "cs", "csh" -> "compute";
                default -> throw new IOException("Unknown shader stage: " + field);
            };
            if (result.containsKey(name)) throw new IOException("Duplicate shader stage: " + name);
            result.put(name, LuaPostEffects.source(value.get(field).checkjstring()));
        }
        if (result.containsKey("compute")) {
            if (result.size() != 1) throw new IOException("Compute must be a separate pass");
        } else {
            if (!result.containsKey("fragment")) throw new IOException("Graphics shaders require fragment");
            if (result.containsKey("tess_control") != result.containsKey("tess_evaluation"))
                throw new IOException("Supply both tess_control and tess_evaluation");
        }
        return new LuaShaderStages(target, Map.copyOf(result), samplers);
    }

    boolean tessellation() { return stages.containsKey("tess_control"); }
}
