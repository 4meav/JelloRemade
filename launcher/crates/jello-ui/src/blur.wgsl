// Backdrop blur: 4x4 box downsample, then a separable Gaussian at quarter resolution.
struct B {
    dir: vec2<f32>,    // texel step (in source texels) along the blur axis
    texel: vec2<f32>,  // 1 / source size
    sigma: f32,        // in source texels
    radius: f32,
    _p: vec2<f32>,
};
@group(0) @binding(0) var<uniform> u: B;
@group(0) @binding(1) var samp: sampler;
@group(0) @binding(2) var src: texture_2d<f32>;

struct VOut {
    @builtin(position) pos: vec4<f32>,
    @location(0) uv: vec2<f32>,
};

@vertex
fn vs(@builtin(vertex_index) vi: u32) -> VOut {
    let c = vec2<f32>(f32((vi << 1u) & 2u), f32(vi & 2u));
    var o: VOut;
    o.pos = vec4<f32>(c * 2.0 - 1.0, 0.0, 1.0);
    o.uv = vec2<f32>(c.x, 1.0 - c.y);
    return o;
}

@fragment
fn fs_down(in: VOut) -> @location(0) vec4<f32> {
    let o = u.texel;
    var s = textureSampleLevel(src, samp, in.uv + vec2<f32>(-1.0, -1.0) * o, 0.0);
    s += textureSampleLevel(src, samp, in.uv + vec2<f32>(1.0, -1.0) * o, 0.0);
    s += textureSampleLevel(src, samp, in.uv + vec2<f32>(-1.0, 1.0) * o, 0.0);
    s += textureSampleLevel(src, samp, in.uv + vec2<f32>(1.0, 1.0) * o, 0.0);
    return s * 0.25;
}

@fragment
fn fs_blur(in: VOut) -> @location(0) vec4<f32> {
    var sum = vec4<f32>(0.0);
    var wsum = 0.0;
    let n = i32(u.radius);
    for (var i = -n; i <= n; i = i + 1) {
        let fi = f32(i);
        let w = exp(-(fi * fi) / (2.0 * u.sigma * u.sigma));
        sum += textureSampleLevel(src, samp, in.uv + u.dir * u.texel * fi, 0.0) * w;
        wsum += w;
    }
    return sum / wsum;
}
