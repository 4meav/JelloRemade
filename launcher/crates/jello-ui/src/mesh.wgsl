// Mesh parts (model3d::MeshPart): vertices arrive in clip space like the player's; the texture is tinted by the
// vertex colour (straight alpha) and sampled nearest. The model's target is composited premultiplied (shaders.wgsl).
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
@group(0) @binding(0) var tex: texture_2d<f32>;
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

fn texel(in: VOut) -> vec4<f32> {
    return textureSampleLevel(tex, samp, in.uv, 0.0) * in.color;
}

// Opaque, cut out under 10% alpha (as the game's cut-out entity shader).
@fragment
fn fs_cutout(in: VOut) -> @location(0) vec4<f32> {
    let c = texel(in);
    if (c.a < 0.1) {
        discard;
    }
    return vec4<f32>(c.rgb * in.shade, 1.0);
}

// See-through: premultiplied, blended One / OneMinusSrcAlpha.
@fragment
fn fs_translucent(in: VOut) -> @location(0) vec4<f32> {
    let c = texel(in);
    return vec4<f32>(c.rgb * in.shade * c.a, c.a);
}

// Glow: colour added (One / One) and alpha kept, so where nothing is behind it the composite adds it to the page.
@fragment
fn fs_additive(in: VOut) -> @location(0) vec4<f32> {
    let c = texel(in);
    return vec4<f32>(c.rgb * c.a, 0.0);
}
