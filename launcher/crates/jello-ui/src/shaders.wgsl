// Jello UI: one instanced pipeline for rounded boxes (fill, gradient, border, inset highlights,
// drop shadow, backdrop blur), images and icon masks. All coordinates are physical pixels.

struct Globals {
    screen: vec2<f32>,
    _pad: vec2<f32>,
};

struct Inst {
    rect: vec4<f32>,    // x, y, w, h
    clip: vec4<f32>,    // x0, y0, x1, y1
    c0: vec4<f32>,      // gradient stop 0 / image tint (straight rgba)
    c1: vec4<f32>,
    c2: vec4<f32>,
    border: vec4<f32>,
    shadow: vec4<f32>,
    uv: vec4<f32>,      // u0 v0 u1 v1
    p0: vec4<f32>,      // radius, border width, kind (0 box, 1 image, 2 mask), alpha
    p1: vec4<f32>,      // gradient angle (rad), mid stop, shadow sigma, shadow dy
    p2: vec4<f32>,      // highlight top, highlight bottom, backdrop saturation (0 = none), highlight offset
};

@group(0) @binding(0) var<uniform> g: Globals;
@group(0) @binding(1) var samp: sampler;
@group(0) @binding(2) var blur_tex: texture_2d<f32>;
@group(0) @binding(3) var<storage, read> insts: array<Inst>;
@group(1) @binding(0) var img: texture_2d<f32>;

struct VOut {
    @builtin(position) pos: vec4<f32>,
    @location(0) @interpolate(flat) idx: u32,
    @location(1) px: vec2<f32>,
};

@vertex
fn vs(@builtin(vertex_index) vi: u32, @builtin(instance_index) ii: u32) -> VOut {
    let I = insts[ii];
    let corner = vec2<f32>(f32(vi & 1u), f32((vi >> 1u) & 1u));
    var pad = 2.0;
    if (I.shadow.a > 0.0) {
        pad = 3.0 * I.p1.z + abs(I.p1.w) + 2.0;
    }
    let lo = max(I.rect.xy - vec2<f32>(pad), I.clip.xy);
    let hi = min(I.rect.xy + I.rect.zw + vec2<f32>(pad), I.clip.zw);
    let p = mix(lo, hi, corner);
    var o: VOut;
    o.pos = vec4<f32>(p.x / g.screen.x * 2.0 - 1.0, 1.0 - p.y / g.screen.y * 2.0, 0.0, 1.0);
    o.idx = ii;
    o.px = p;
    return o;
}

fn sd_rr(p: vec2<f32>, half: vec2<f32>, r: f32) -> f32 {
    let q = abs(p) - half + vec2<f32>(r);
    return length(max(q, vec2<f32>(0.0))) + min(max(q.x, q.y), 0.0) - r;
}

fn cover(d: f32) -> f32 {
    return clamp(0.5 - d, 0.0, 1.0);
}

fn erf_approx(x: f32) -> f32 {
    let a = 0.147;
    let x2 = x * x;
    return sign(x) * sqrt(1.0 - exp(-x2 * (1.2732395 + a * x2) / (1.0 + a * x2)));
}

fn premul(c: vec4<f32>) -> vec4<f32> {
    return vec4<f32>(c.rgb * c.a, c.a);
}

fn over(top: vec4<f32>, bot: vec4<f32>) -> vec4<f32> {
    return top + bot * (1.0 - top.a);
}

@fragment
fn fs(in: VOut) -> @location(0) vec4<f32> {
    let I = insts[in.idx];
    let kind = I.p0.z;
    let alpha = I.p0.w;
    let half = I.rect.zw * 0.5;
    let p = in.px - (I.rect.xy + half);
    let r = min(I.p0.x, min(half.x, half.y));
    let d = sd_rr(p, half, r);
    let cov = cover(d);

    if (kind > 0.5) {
        let uv = mix(I.uv.xy, I.uv.zw, (in.px - I.rect.xy) / I.rect.zw);
        let s = textureSampleLevel(img, samp, uv, 0.0);
        var c: vec4<f32>;
        if (kind < 1.5) {
            c = vec4<f32>(s.rgb * I.c0.rgb * s.a * I.c0.a, s.a * I.c0.a);
        } else if (kind < 2.5) {
            c = vec4<f32>(I.c0.rgb * I.c0.a * s.r, I.c0.a * s.r);
        } else {
            // already premultiplied (an off-screen 3D model)
            c = s * I.c0.a;
        }
        return c * cov * alpha;
    }

    let bw = I.p0.y;
    let dp = d + bw; // padding-box distance
    var col = vec4<f32>(0.0);

    let sat = I.p2.z;
    if (sat > 0.0) {
        var b = textureSampleLevel(blur_tex, samp, in.px / g.screen, 0.0).rgb;
        let lum = dot(b, vec3<f32>(0.213, 0.715, 0.072));
        b = clamp(vec3<f32>(lum) + (b - vec3<f32>(lum)) * sat, vec3<f32>(0.0), vec3<f32>(1.0));
        col = vec4<f32>(b, 1.0);
    }

    // linear-gradient(angle, c0 0%, c1 mid, c2 100%) with CSS gradient-line length
    let ang = I.p1.x;
    let dir = vec2<f32>(sin(ang), -cos(ang));
    let glen = max(abs(I.rect.z * sin(ang)) + abs(I.rect.w * cos(ang)), 1.0);
    let t = clamp(dot(p, dir) / glen + 0.5, 0.0, 1.0);
    let mid = max(abs(I.p1.y), 0.0001);
    var f: vec4<f32>;
    if (I.p1.y < 0.0) {
        f = premul(select(I.c1, I.c0, t < mid));
    } else if (t < mid) {
        f = mix(premul(I.c0), premul(I.c1), t / mid);
    } else {
        f = mix(premul(I.c1), premul(I.c2), (t - mid) / max(1.0 - mid, 0.0001));
    }
    col = over(f, col);

    if (bw > 0.0) {
        let ring = 1.0 - cover(dp);
        col = over(premul(I.border) * ring, col);
    }

    let pin = cover(dp);
    let off = I.p2.w;
    if (I.p2.x > 0.0) {
        let ds = sd_rr(p - vec2<f32>(0.0, off), half, r) + bw;
        let strip = pin * (1.0 - cover(ds));
        col = over(vec4<f32>(I.p2.x * strip), col);
    }
    if (I.p2.y > 0.0) {
        let ds = sd_rr(p + vec2<f32>(0.0, off), half, r) + bw;
        let strip = pin * (1.0 - cover(ds));
        col = over(vec4<f32>(I.p2.y * strip), col);
    }

    var o = col * cov;
    if (I.shadow.a > 0.0) {
        let sig = max(I.p1.z, 0.01);
        let ds = sd_rr(p - vec2<f32>(0.0, I.p1.w), half, r);
        let sa = I.shadow.a * (0.5 - 0.5 * erf_approx(ds / (sig * 1.41421356)));
        o = o + vec4<f32>(I.shadow.rgb * sa, sa) * (1.0 - cov);
    }
    return o * alpha;
}
