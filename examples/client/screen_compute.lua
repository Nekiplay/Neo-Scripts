-- Вычислительный шейдер с эффектом печати в двух цветах.
local stages = {
    compute = [[#version 430
layout(local_size_x=8, local_size_y=8, local_size_z=1) in;
layout(binding=0) uniform sampler2D InSampler;
layout(binding=1, rgba8) writeonly uniform image2D OutImage;
void main() {
    ivec2 p = ivec2(gl_GlobalInvocationID.xy);
    if (any(greaterThanEqual(p, imageSize(OutImage)))) return;
    vec4 src = texelFetch(InSampler, p, 0);
    float luma = dot(src.rgb, vec3(0.2126, 0.7152, 0.0722));
    vec3 ink = mix(vec3(0.07,0.03,0.19), vec3(0.42,1.0,0.86), smoothstep(0.03,0.85,luma));
    imageStore(OutImage, p, vec4(ink, src.a));
}
]]
}

registerWorldRenderer(function(ctx)
    local ok, err = ctx.renderShader("screen", {source = stages})
    if not ok then error(err) end
end)
