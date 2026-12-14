// The player model: vertices arrive in clip space (see model3d.rs), the skin is sampled with nearest filtering.
struct VIn {
    @location(0) pos: vec4<f32>,
    @location(1) uv: vec2<f32>,
    @location(2) color: vec4<f32>,
    @location(3) shade: f32,
};
struct VOut {
    @builtin(position) pos: vec4<f32>,
    @location(0) uv: vec2<f32>,
    @location(1) color: vec4<f32>,
    @location(2) shade: f32,
};
@group(0) @binding(0) var skin: texture_2d<f32>;
@group(0) @binding(1) var samp: sampler;

@vertex
fn vs(v: VIn) -> VOut {
    var o: VOut;
    o.pos = v.pos;
    o.uv = v.uv;
    o.color = v.color;
    o.shade = v.shade;
    return o;
}

@fragment
fn fs(in: VOut) -> @location(0) vec4<f32> {
    var c = in.color.rgb;
    if (in.color.a < 0.5) {
        let s = textureSampleLevel(skin, samp, in.uv, 0.0);
        if (s.a < 0.5) {
            discard;
        }
        c = s.rgb;
    }
    return vec4<f32>(c * in.shade, 1.0);
}
