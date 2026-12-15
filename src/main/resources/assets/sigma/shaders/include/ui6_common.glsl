#ifndef SIGMA_UI6_COMMON_GLSL
#define SIGMA_UI6_COMMON_GLSL

// Jello UI 6 shared shader code (docs/jello6/UI_ENGINE.md). Every distance below is in framebuffer pixels.
//
// All UI 6 GUI pipelines share one vertex shader (core/ui6.vsh) and one vertex format (the Sigma GUI format, so one CPU
// emitter serves them), and use the attributes like this:
//   Color      fill / tint / shadow / text colour
//   UV0        local position from the shape centre in px (vLocal); the atlas coordinate for text
//   UV1        half size of the shape, px * 8
//   UV2        corner radius px * 16, and border width / shadow sigma px * 16
//   UV3        border colour (rgb24, a8) as exact floats; the backdrop texture coordinate for glass
//   LineWidth  per-primitive parameter (feather, image crop, glass settings)

// Signed distance to a rounded box centred on the origin: b is the half size, r the corner radius.
float ui6_sd_round_box(vec2 p, vec2 b, float r) {
    r = min(r, min(b.x, b.y));
    vec2 q = abs(p) - b + vec2(r);
    return length(max(q, vec2(0.0))) + min(max(q.x, q.y), 0.0) - r;
}

// Pixel coverage from the signed distance at the pixel centre: a linear ramp one feather wide across the edge.
float ui6_cover(float sd, float feather) {
    return clamp(0.5 - sd / max(feather, 0.001), 0.0, 1.0);
}

// Winitzki's approximation of erf (error below 2e-4), for Gaussian soft edges.
float ui6_erf(float x) {
    float x2 = x * x;
    float a = 0.147;
    float t = x2 * (1.2732395 + a * x2) / (1.0 + a * x2);
    return sign(x) * sqrt(1.0 - exp(-t));
}

// A colour sent as rgb24 in one float and alpha 0..255 in another (both exact: below 2^24).
vec4 ui6_unpack_color(vec2 pk) {
    float rgb = pk.x;
    float r = floor(rgb / 65536.0);
    float g = floor((rgb - r * 65536.0) / 256.0);
    float b = rgb - r * 65536.0 - g * 256.0;
    return vec4(r, g, b, pk.y) / 255.0;
}

#endif
