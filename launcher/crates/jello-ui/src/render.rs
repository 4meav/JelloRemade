//! The wgpu renderer. One instanced pipeline draws every box / image / icon; glass panels sample a
//! pre-blurred copy of the wallpaper; text goes through glyphon, one text pass per layer.
use crate::icons::ATLAS_SIZE;
use crate::model3d::{self, Vertex};
use crate::ui::{FrameData, Image, Inst, MODEL_TEX_BASE, Tex, Ui};
use bytemuck::{Pod, Zeroable};
use glyphon::{Cache, ColorMode, Resolution, TextArea, TextAtlas, TextBounds, TextRenderer, Viewport};
use std::borrow::Cow;
use std::collections::HashMap;
use std::hash::{DefaultHasher, Hash, Hasher};
use wgpu::util::DeviceExt;

pub const FORMAT: wgpu::TextureFormat = wgpu::TextureFormat::Bgra8Unorm;
/// Page background colour from the mocks (`#0e3a44`), shown until the wallpaper is drawn.
const CLEAR: wgpu::Color = wgpu::Color { r: 0.0549, g: 0.2275, b: 0.2667, a: 1.0 };

#[repr(C)]
#[derive(Clone, Copy, Pod, Zeroable)]
struct Globals {
    screen: [f32; 2],
    _pad: [f32; 2],
}

#[repr(C)]
#[derive(Clone, Copy, Pod, Zeroable)]
struct BlurU {
    dir: [f32; 2],
    texel: [f32; 2],
    sigma: f32,
    radius: f32,
    _p: [f32; 2],
}

struct GpuTex {
    tex: wgpu::Texture,
    bind: wgpu::BindGroup,
}

const MSAA: u32 = 4;
const DEPTH: wgpu::TextureFormat = wgpu::TextureFormat::Depth32Float;
/// Frames a model target or skin texture may go unused before it is freed.
const MODEL_KEEP: u64 = 600;

/// The off-screen target of one 3D model on screen.
struct ModelTarget {
    w: u32,
    h: u32,
    hash: u64,
    msaa: wgpu::TextureView,
    depth: wgpu::TextureView,
    resolve: wgpu::TextureView,
    bind: wgpu::BindGroup,
    last_used: u64,
}

struct SkinGpu {
    bind: wgpu::BindGroup,
    _tex: wgpu::Texture,
    last_used: u64,
}

struct Targets {
    size: (u32, u32),
    bg: wgpu::Texture,
    bg_view: wgpu::TextureView,
    q1_view: wgpu::TextureView,
    q2_view: wgpu::TextureView,
    _q1: wgpu::Texture,
    _q2: wgpu::Texture,
    down: wgpu::BindGroup,
    horiz: wgpu::BindGroup,
    vert: wgpu::BindGroup,
    _bufs: [wgpu::Buffer; 3],
    backdrop_hash: u64,
}

pub struct Gfx {
    pub device: wgpu::Device,
    pub queue: wgpu::Queue,
    box_pipe: wgpu::RenderPipeline,
    down_pipe: wgpu::RenderPipeline,
    blur_pipe: wgpu::RenderPipeline,
    layout0: wgpu::BindGroupLayout,
    layout1: wgpu::BindGroupLayout,
    blur_layout: wgpu::BindGroupLayout,
    sampler: wgpu::Sampler,
    globals: wgpu::Buffer,
    insts: wgpu::Buffer,
    insts_cap: usize,
    textures: Vec<GpuTex>,
    /// Virtual handle (from `Ui::upload_image`) -> index into `textures`.
    remap: HashMap<Tex, Tex>,
    /// Slots of `textures` whose image was freed, reused by the next upload.
    free_slots: Vec<Tex>,
    targets: Option<Targets>,
    model_pipe: wgpu::RenderPipeline,
    /// Mesh parts (`model3d::MeshPart`): cut-out, see-through and glow.
    mesh_pipes: [wgpu::RenderPipeline; 3],
    model_layout: wgpu::BindGroupLayout,
    model_sampler: wgpu::Sampler,
    model_targets: HashMap<u64, ModelTarget>,
    skins: HashMap<u64, SkinGpu>,
    /// Target keys of this frame's models, in `FrameData::models` order.
    frame_models: Vec<u64>,
    frame_no: u64,
    offscreen: Option<(wgpu::Texture, (u32, u32))>,
    // text
    viewport: Viewport,
    atlas: TextAtlas,
    text_renderers: Vec<TextRenderer>,
    pub adapter_name: String,
}

impl Gfx {
    /// Create the device. Pass the window surface so the adapter is guaranteed to present to it.
    pub fn new(instance: &wgpu::Instance, surface: Option<&wgpu::Surface<'_>>) -> anyhow::Result<Gfx> {
        let adapter = pollster::block_on(instance.request_adapter(&wgpu::RequestAdapterOptions {
            power_preference: wgpu::PowerPreference::LowPower,
            compatible_surface: surface,
            ..Default::default()
        }))?;
        let adapter_name = adapter.get_info().name;
        let (device, queue) = pollster::block_on(adapter.request_device(&wgpu::DeviceDescriptor::default()))?;

        let ui_mod = device.create_shader_module(wgpu::ShaderModuleDescriptor { label: Some("ui"), source: wgpu::ShaderSource::Wgsl(Cow::Borrowed(include_str!("shaders.wgsl"))) });
        let blur_mod = device.create_shader_module(wgpu::ShaderModuleDescriptor { label: Some("blur"), source: wgpu::ShaderSource::Wgsl(Cow::Borrowed(include_str!("blur.wgsl"))) });

        let tex_entry = |binding| wgpu::BindGroupLayoutEntry {
            binding,
            visibility: wgpu::ShaderStages::FRAGMENT,
            ty: wgpu::BindingType::Texture { sample_type: wgpu::TextureSampleType::Float { filterable: true }, view_dimension: wgpu::TextureViewDimension::D2, multisampled: false },
            count: None,
        };
        let samp_entry = |binding| wgpu::BindGroupLayoutEntry { binding, visibility: wgpu::ShaderStages::FRAGMENT, ty: wgpu::BindingType::Sampler(wgpu::SamplerBindingType::Filtering), count: None };
        let layout0 = device.create_bind_group_layout(&wgpu::BindGroupLayoutDescriptor {
            label: Some("g0"),
            entries: &[
                wgpu::BindGroupLayoutEntry {
                    binding: 0,
                    visibility: wgpu::ShaderStages::VERTEX_FRAGMENT,
                    ty: wgpu::BindingType::Buffer { ty: wgpu::BufferBindingType::Uniform, has_dynamic_offset: false, min_binding_size: None },
                    count: None,
                },
                samp_entry(1),
                tex_entry(2),
                wgpu::BindGroupLayoutEntry {
                    binding: 3,
                    visibility: wgpu::ShaderStages::VERTEX_FRAGMENT,
                    ty: wgpu::BindingType::Buffer { ty: wgpu::BufferBindingType::Storage { read_only: true }, has_dynamic_offset: false, min_binding_size: None },
                    count: None,
                },
            ],
        });
        let layout1 = device.create_bind_group_layout(&wgpu::BindGroupLayoutDescriptor { label: Some("g1"), entries: &[tex_entry(0)] });
        let blur_layout = device.create_bind_group_layout(&wgpu::BindGroupLayoutDescriptor {
            label: Some("blur"),
            entries: &[
                wgpu::BindGroupLayoutEntry {
                    binding: 0,
                    visibility: wgpu::ShaderStages::FRAGMENT,
                    ty: wgpu::BindingType::Buffer { ty: wgpu::BufferBindingType::Uniform, has_dynamic_offset: false, min_binding_size: None },
                    count: None,
                },
                samp_entry(1),
                tex_entry(2),
            ],
        });

        let premul = wgpu::BlendState {
            color: wgpu::BlendComponent { src_factor: wgpu::BlendFactor::One, dst_factor: wgpu::BlendFactor::OneMinusSrcAlpha, operation: wgpu::BlendOperation::Add },
            alpha: wgpu::BlendComponent { src_factor: wgpu::BlendFactor::One, dst_factor: wgpu::BlendFactor::OneMinusSrcAlpha, operation: wgpu::BlendOperation::Add },
        };
        let box_layout = device.create_pipeline_layout(&wgpu::PipelineLayoutDescriptor { label: Some("box"), bind_group_layouts: &[Some(&layout0), Some(&layout1)], immediate_size: 0 });
        let box_pipe = device.create_render_pipeline(&wgpu::RenderPipelineDescriptor {
            label: Some("box"),
            layout: Some(&box_layout),
            vertex: wgpu::VertexState { module: &ui_mod, entry_point: Some("vs"), compilation_options: Default::default(), buffers: &[] },
            fragment: Some(wgpu::FragmentState {
                module: &ui_mod,
                entry_point: Some("fs"),
                compilation_options: Default::default(),
                targets: &[Some(wgpu::ColorTargetState { format: FORMAT, blend: Some(premul), write_mask: wgpu::ColorWrites::ALL })],
            }),
            primitive: wgpu::PrimitiveState { topology: wgpu::PrimitiveTopology::TriangleStrip, ..Default::default() },
            depth_stencil: None,
            multisample: wgpu::MultisampleState::default(),
            multiview_mask: None,
            cache: None,
        });
        let blur_pl = device.create_pipeline_layout(&wgpu::PipelineLayoutDescriptor { label: Some("blur"), bind_group_layouts: &[Some(&blur_layout)], immediate_size: 0 });
        let mk_blur = |entry: &str| {
            device.create_render_pipeline(&wgpu::RenderPipelineDescriptor {
                label: Some(entry),
                layout: Some(&blur_pl),
                vertex: wgpu::VertexState { module: &blur_mod, entry_point: Some("vs"), compilation_options: Default::default(), buffers: &[] },
                fragment: Some(wgpu::FragmentState {
                    module: &blur_mod,
                    entry_point: Some(entry),
                    compilation_options: Default::default(),
                    targets: &[Some(wgpu::ColorTargetState { format: FORMAT, blend: None, write_mask: wgpu::ColorWrites::ALL })],
                }),
                primitive: wgpu::PrimitiveState::default(),
                depth_stencil: None,
                multisample: wgpu::MultisampleState::default(),
                multiview_mask: None,
                cache: None,
            })
        };
        let down_pipe = mk_blur("fs_down");
        let blur_pipe = mk_blur("fs_blur");

        let sampler = device.create_sampler(&wgpu::SamplerDescriptor {
            address_mode_u: wgpu::AddressMode::ClampToEdge,
            address_mode_v: wgpu::AddressMode::ClampToEdge,
            mag_filter: wgpu::FilterMode::Linear,
            min_filter: wgpu::FilterMode::Linear,
            mipmap_filter: wgpu::MipmapFilterMode::Linear,
            ..Default::default()
        });
        let model_mod = device.create_shader_module(wgpu::ShaderModuleDescriptor { label: Some("model"), source: wgpu::ShaderSource::Wgsl(Cow::Borrowed(include_str!("model.wgsl"))) });
        let model_layout = device.create_bind_group_layout(&wgpu::BindGroupLayoutDescriptor {
            label: Some("model"),
            entries: &[
                tex_entry(0),
                wgpu::BindGroupLayoutEntry { binding: 1, visibility: wgpu::ShaderStages::FRAGMENT, ty: wgpu::BindingType::Sampler(wgpu::SamplerBindingType::NonFiltering), count: None },
            ],
        });
        let model_pl = device.create_pipeline_layout(&wgpu::PipelineLayoutDescriptor { label: Some("model"), bind_group_layouts: &[Some(&model_layout)], immediate_size: 0 });
        let model_pipe = device.create_render_pipeline(&wgpu::RenderPipelineDescriptor {
            label: Some("model"),
            layout: Some(&model_pl),
            vertex: wgpu::VertexState {
                module: &model_mod,
                entry_point: Some("vs"),
                compilation_options: Default::default(),
                buffers: &[Some(wgpu::VertexBufferLayout {
                    array_stride: size_of::<Vertex>() as u64,
                    step_mode: wgpu::VertexStepMode::Vertex,
                    attributes: &wgpu::vertex_attr_array![0 => Float32x4, 1 => Float32x2, 2 => Float32x4, 3 => Float32],
                })],
            },
            fragment: Some(wgpu::FragmentState {
                module: &model_mod,
                entry_point: Some("fs"),
                compilation_options: Default::default(),
                targets: &[Some(wgpu::ColorTargetState { format: FORMAT, blend: None, write_mask: wgpu::ColorWrites::ALL })],
            }),
            primitive: wgpu::PrimitiveState::default(),
            depth_stencil: Some(wgpu::DepthStencilState { format: DEPTH, depth_write_enabled: Some(true), depth_compare: Some(wgpu::CompareFunction::Less), stencil: Default::default(), bias: Default::default() }),
            multisample: wgpu::MultisampleState { count: MSAA, mask: !0, alpha_to_coverage_enabled: false },
            multiview_mask: None,
            cache: None,
        });
        let mesh_mod = device.create_shader_module(wgpu::ShaderModuleDescriptor { label: Some("mesh"), source: wgpu::ShaderSource::Wgsl(Cow::Borrowed(include_str!("mesh.wgsl"))) });
        let add = wgpu::BlendState {
            color: wgpu::BlendComponent { src_factor: wgpu::BlendFactor::One, dst_factor: wgpu::BlendFactor::One, operation: wgpu::BlendOperation::Add },
            alpha: wgpu::BlendComponent { src_factor: wgpu::BlendFactor::Zero, dst_factor: wgpu::BlendFactor::One, operation: wgpu::BlendOperation::Add },
        };
        let mesh_pipe = |entry: &str, blend: Option<wgpu::BlendState>, depth_write: bool| {
            device.create_render_pipeline(&wgpu::RenderPipelineDescriptor {
                label: Some("mesh"),
                layout: Some(&model_pl),
                vertex: wgpu::VertexState {
                    module: &mesh_mod,
                    entry_point: Some("vs"),
                    compilation_options: Default::default(),
                    buffers: &[Some(wgpu::VertexBufferLayout {
                        array_stride: size_of::<Vertex>() as u64,
                        step_mode: wgpu::VertexStepMode::Vertex,
                        attributes: &wgpu::vertex_attr_array![0 => Float32x4, 1 => Float32x2, 2 => Float32x4, 3 => Float32],
                    })],
                },
                fragment: Some(wgpu::FragmentState { module: &mesh_mod, entry_point: Some(entry), compilation_options: Default::default(), targets: &[Some(wgpu::ColorTargetState { format: FORMAT, blend, write_mask: wgpu::ColorWrites::ALL })] }),
                primitive: wgpu::PrimitiveState::default(),
                depth_stencil: Some(wgpu::DepthStencilState { format: DEPTH, depth_write_enabled: Some(depth_write), depth_compare: Some(wgpu::CompareFunction::Less), stencil: Default::default(), bias: Default::default() }),
                multisample: wgpu::MultisampleState { count: MSAA, mask: !0, alpha_to_coverage_enabled: false },
                multiview_mask: None,
                cache: None,
            })
        };
        let mesh_pipes = [mesh_pipe("fs_cutout", None, true), mesh_pipe("fs_translucent", Some(premul), false), mesh_pipe("fs_additive", Some(add), false)];
        let model_sampler = device.create_sampler(&wgpu::SamplerDescriptor { mag_filter: wgpu::FilterMode::Nearest, min_filter: wgpu::FilterMode::Nearest, ..Default::default() });
        let globals = device.create_buffer(&wgpu::BufferDescriptor { label: Some("globals"), size: 16, usage: wgpu::BufferUsages::UNIFORM | wgpu::BufferUsages::COPY_DST, mapped_at_creation: false });
        let insts_cap = 1024;
        let insts = device.create_buffer(&wgpu::BufferDescriptor { label: Some("insts"), size: (insts_cap * size_of::<Inst>()) as u64, usage: wgpu::BufferUsages::STORAGE | wgpu::BufferUsages::COPY_DST, mapped_at_creation: false });

        let cache = Cache::new(&device);
        let viewport = Viewport::new(&device, &cache);
        let atlas = TextAtlas::with_color_mode(&device, &queue, &cache, FORMAT, ColorMode::Web);

        let mut gfx = Gfx {
            device,
            queue,
            box_pipe,
            down_pipe,
            blur_pipe,
            layout0,
            layout1,
            blur_layout,
            sampler,
            globals,
            insts,
            insts_cap,
            textures: Vec::new(),
            remap: HashMap::new(),
            free_slots: Vec::new(),
            targets: None,
            model_pipe,
            mesh_pipes,
            model_layout,
            model_sampler,
            model_targets: HashMap::new(),
            skins: HashMap::new(),
            frame_models: Vec::new(),
            frame_no: 0,
            offscreen: None,
            viewport,
            atlas,
            text_renderers: Vec::new(),
            adapter_name,
        };
        // 0: 1x1 white, 1: icon atlas (R8)
        gfx.create_texture(&[255, 255, 255, 255], 1, 1, wgpu::TextureFormat::Rgba8Unorm, 1);
        let zeros = vec![0u8; (ATLAS_SIZE * ATLAS_SIZE) as usize];
        gfx.create_texture(&zeros, ATLAS_SIZE, ATLAS_SIZE, wgpu::TextureFormat::R8Unorm, 1);
        Ok(gfx)
    }

    fn create_texture(&mut self, data: &[u8], w: u32, h: u32, format: wgpu::TextureFormat, mips: u32) -> Tex {
        let tex = self.device.create_texture(&wgpu::TextureDescriptor {
            label: None,
            size: wgpu::Extent3d { width: w, height: h, depth_or_array_layers: 1 },
            mip_level_count: mips,
            sample_count: 1,
            dimension: wgpu::TextureDimension::D2,
            format,
            usage: wgpu::TextureUsages::TEXTURE_BINDING | wgpu::TextureUsages::COPY_DST,
            view_formats: &[],
        });
        let bpp = if format == wgpu::TextureFormat::R8Unorm { 1 } else { 4 };
        let mut level: Vec<u8> = data.to_vec();
        let (mut lw, mut lh) = (w, h);
        for m in 0..mips {
            self.queue.write_texture(
                wgpu::TexelCopyTextureInfo { texture: &tex, mip_level: m, origin: wgpu::Origin3d::ZERO, aspect: wgpu::TextureAspect::All },
                &level,
                wgpu::TexelCopyBufferLayout { offset: 0, bytes_per_row: Some(lw * bpp), rows_per_image: Some(lh) },
                wgpu::Extent3d { width: lw, height: lh, depth_or_array_layers: 1 },
            );
            if m + 1 < mips {
                let (nw, nh) = ((lw / 2).max(1), (lh / 2).max(1));
                let mut next = vec![0u8; (nw * nh * 4) as usize];
                for y in 0..nh {
                    for x in 0..nw {
                        for c in 0..4 {
                            let mut s = 0u32;
                            for (dx, dy) in [(0, 0), (1, 0), (0, 1), (1, 1)] {
                                let (sx, sy) = ((x * 2 + dx).min(lw - 1), (y * 2 + dy).min(lh - 1));
                                s += level[((sy * lw + sx) * 4 + c) as usize] as u32;
                            }
                            next[((y * nw + x) * 4 + c) as usize] = (s / 4) as u8;
                        }
                    }
                }
                level = next;
                (lw, lh) = (nw, nh);
            }
        }
        let view = tex.create_view(&wgpu::TextureViewDescriptor::default());
        let bind = self.device.create_bind_group(&wgpu::BindGroupDescriptor { label: None, layout: &self.layout1, entries: &[wgpu::BindGroupEntry { binding: 0, resource: wgpu::BindingResource::TextureView(&view) }] });
        if let Some(slot) = self.free_slots.pop() {
            self.textures[slot as usize] = GpuTex { tex, bind };
            return slot;
        }
        self.textures.push(GpuTex { tex, bind });
        (self.textures.len() - 1) as Tex
    }

    /// Upload an RGBA8 image (straight alpha). `mips` builds a mip chain for smoother downscaling.
    pub fn load_image(&mut self, rgba: &[u8], w: u32, h: u32, mips: bool) -> Image {
        let levels = if mips { (32 - w.max(h).leading_zeros()).max(1) } else { 1 };
        let tex = self.create_texture(rgba, w, h, wgpu::TextureFormat::Rgba8Unorm, levels);
        Image { tex, w: w as f32, h: h as f32 }
    }

    /// Configure the window surface for the current size.
    pub fn configure_surface(&self, surface: &wgpu::Surface<'_>, w: u32, h: u32) {
        surface.configure(
            &self.device,
            &wgpu::SurfaceConfiguration {
                usage: wgpu::TextureUsages::RENDER_ATTACHMENT,
                format: FORMAT,
                width: w.max(1),
                height: h.max(1),
                present_mode: wgpu::PresentMode::AutoVsync,
                desired_maximum_frame_latency: 2,
                alpha_mode: wgpu::CompositeAlphaMode::Opaque,
                view_formats: vec![],
                color_space: wgpu::SurfaceColorSpace::Auto,
            },
        );
    }

    fn ensure_targets(&mut self, size: (u32, u32)) {
        if self.targets.as_ref().is_some_and(|t| t.size == size) {
            return;
        }
        let mk = |w: u32, h: u32| {
            self.device.create_texture(&wgpu::TextureDescriptor {
                label: None,
                size: wgpu::Extent3d { width: w.max(1), height: h.max(1), depth_or_array_layers: 1 },
                mip_level_count: 1,
                sample_count: 1,
                dimension: wgpu::TextureDimension::D2,
                format: FORMAT,
                usage: wgpu::TextureUsages::RENDER_ATTACHMENT | wgpu::TextureUsages::TEXTURE_BINDING,
                view_formats: &[],
            })
        };
        let (w, h) = size;
        let (qw, qh) = ((w / 4).max(1), (h / 4).max(1));
        let bg = mk(w, h);
        let q1 = mk(qw, qh);
        let q2 = mk(qw, qh);
        let bg_view = bg.create_view(&Default::default());
        let q1_view = q1.create_view(&Default::default());
        let q2_view = q2.create_view(&Default::default());
        let buf = |u: BlurU| self.device.create_buffer_init(&wgpu::util::BufferInitDescriptor { label: None, contents: bytemuck::bytes_of(&u), usage: wgpu::BufferUsages::UNIFORM | wgpu::BufferUsages::COPY_DST });
        // sigma is set per frame scale in `render`; placeholder values here are rewritten each frame.
        let b_down = buf(BlurU { dir: [0.0; 2], texel: [0.5 / qw as f32 * 0.0 + 1.0 / w as f32, 1.0 / h as f32], sigma: 1.0, radius: 1.0, _p: [0.0; 2] });
        let b_h = buf(BlurU { dir: [1.0, 0.0], texel: [1.0 / qw as f32, 1.0 / qh as f32], sigma: 7.0, radius: 21.0, _p: [0.0; 2] });
        let b_v = buf(BlurU { dir: [0.0, 1.0], texel: [1.0 / qw as f32, 1.0 / qh as f32], sigma: 7.0, radius: 21.0, _p: [0.0; 2] });
        let mkbg = |b: &wgpu::Buffer, v: &wgpu::TextureView| {
            self.device.create_bind_group(&wgpu::BindGroupDescriptor {
                label: None,
                layout: &self.blur_layout,
                entries: &[
                    wgpu::BindGroupEntry { binding: 0, resource: b.as_entire_binding() },
                    wgpu::BindGroupEntry { binding: 1, resource: wgpu::BindingResource::Sampler(&self.sampler) },
                    wgpu::BindGroupEntry { binding: 2, resource: wgpu::BindingResource::TextureView(v) },
                ],
            })
        };
        let down = mkbg(&b_down, &bg_view);
        let horiz = mkbg(&b_h, &q1_view);
        let vert = mkbg(&b_v, &q2_view);
        self.targets = Some(Targets { size, bg, bg_view, q1_view, q2_view, _q1: q1, _q2: q2, down, horiz, vert, _bufs: [b_down, b_h, b_v], backdrop_hash: 0 });
    }

    fn draw_cmds<'a>(&'a self, pass: &mut wgpu::RenderPass<'a>, layer: &crate::ui::Layer, base: u32) {
        for c in &layer.cmds {
            let bind = if c.tex >= MODEL_TEX_BASE {
                let key = self.frame_models[(c.tex - MODEL_TEX_BASE) as usize];
                &self.model_targets[&key].bind
            } else {
                // an image freed earlier in the frame (or never uploaded) draws as the white texture
                let real = self.remap.get(&c.tex).copied().unwrap_or(c.tex);
                &self.textures.get(real as usize).unwrap_or(&self.textures[0]).bind
            };
            pass.set_bind_group(1, bind, &[]);
            pass.draw(0..4, base + c.start..base + c.start + c.count);
        }
    }

    /// Draw this frame's 3D models into their own targets (each only when it changed).
    fn render_models(&mut self, enc: &mut wgpu::CommandEncoder, models: &[crate::ui::ModelJob]) {
        self.frame_no += 1;
        let now = self.frame_no;
        self.frame_models = models.iter().map(|m| m.key).collect();
        for job in models {
            // skin (and cape) textures, shared by every model that uses the same pixels
            for tex in std::iter::once(&job.model.skin).chain(job.model.cape.as_ref()).chain(job.model.meshes.iter().map(|m| &m.texture)) {
                let skin = self.skins.entry(tex.key).or_insert_with(|| {
                    let gpu = self.device.create_texture(&wgpu::TextureDescriptor {
                        label: Some("skin"),
                        size: wgpu::Extent3d { width: tex.w, height: tex.h, depth_or_array_layers: 1 },
                        mip_level_count: 1,
                        sample_count: 1,
                        dimension: wgpu::TextureDimension::D2,
                        format: wgpu::TextureFormat::Rgba8Unorm,
                        usage: wgpu::TextureUsages::TEXTURE_BINDING | wgpu::TextureUsages::COPY_DST,
                        view_formats: &[],
                    });
                    self.queue.write_texture(
                        wgpu::TexelCopyTextureInfo { texture: &gpu, mip_level: 0, origin: wgpu::Origin3d::ZERO, aspect: wgpu::TextureAspect::All },
                        &tex.rgba,
                        wgpu::TexelCopyBufferLayout { offset: 0, bytes_per_row: Some(tex.w * 4), rows_per_image: Some(tex.h) },
                        wgpu::Extent3d { width: tex.w, height: tex.h, depth_or_array_layers: 1 },
                    );
                    let view = gpu.create_view(&Default::default());
                    let bind = self.device.create_bind_group(&wgpu::BindGroupDescriptor {
                        label: None,
                        layout: &self.model_layout,
                        entries: &[wgpu::BindGroupEntry { binding: 0, resource: wgpu::BindingResource::TextureView(&view) }, wgpu::BindGroupEntry { binding: 1, resource: wgpu::BindingResource::Sampler(&self.model_sampler) }],
                    });
                    SkinGpu { bind, _tex: gpu, last_used: now }
                });
                skin.last_used = now;
            }

            let fresh = !self.model_targets.get(&job.key).is_some_and(|t| t.w == job.w && t.h == job.h);
            if fresh {
                let mk = |format, samples, usage| {
                    self.device
                        .create_texture(&wgpu::TextureDescriptor { label: Some("model"), size: wgpu::Extent3d { width: job.w, height: job.h, depth_or_array_layers: 1 }, mip_level_count: 1, sample_count: samples, dimension: wgpu::TextureDimension::D2, format, usage, view_formats: &[] })
                        .create_view(&Default::default())
                };
                let resolve = mk(FORMAT, 1, wgpu::TextureUsages::RENDER_ATTACHMENT | wgpu::TextureUsages::TEXTURE_BINDING);
                let msaa = mk(FORMAT, MSAA, wgpu::TextureUsages::RENDER_ATTACHMENT);
                let depth = mk(DEPTH, MSAA, wgpu::TextureUsages::RENDER_ATTACHMENT);
                let bind = self.device.create_bind_group(&wgpu::BindGroupDescriptor { label: None, layout: &self.layout1, entries: &[wgpu::BindGroupEntry { binding: 0, resource: wgpu::BindingResource::TextureView(&resolve) }] });
                self.model_targets.insert(job.key, ModelTarget { w: job.w, h: job.h, hash: 0, msaa, depth, resolve, bind, last_used: now });
            }
            let target = self.model_targets.get_mut(&job.key).unwrap();
            target.last_used = now;
            if target.hash == job.hash && !fresh {
                continue;
            }
            target.hash = job.hash;
            let built = model3d::build(&job.model, job.w as f32 / job.h as f32);
            let vbuf = self.device.create_buffer_init(&wgpu::util::BufferInitDescriptor { label: None, contents: bytemuck::cast_slice(&built.body), usage: wgpu::BufferUsages::VERTEX });
            let cbuf = (!built.cape.is_empty()).then(|| self.device.create_buffer_init(&wgpu::util::BufferInitDescriptor { label: None, contents: bytemuck::cast_slice(&built.cape), usage: wgpu::BufferUsages::VERTEX }));
            // mesh parts: (index in `meshes`, buffer, vertex count)
            let mbufs: Vec<(usize, wgpu::Buffer, u32)> = built
                .meshes
                .iter()
                .enumerate()
                .filter(|(_, v)| !v.is_empty())
                .map(|(i, v)| (i, self.device.create_buffer_init(&wgpu::util::BufferInitDescriptor { label: None, contents: bytemuck::cast_slice(v), usage: wgpu::BufferUsages::VERTEX }), v.len() as u32))
                .collect();
            let target = &self.model_targets[&job.key];
            let skin = &self.skins[&job.model.skin.key];
            let mut pass = enc.begin_render_pass(&wgpu::RenderPassDescriptor {
                label: Some("model"),
                color_attachments: &[Some(wgpu::RenderPassColorAttachment { view: &target.msaa, depth_slice: None, resolve_target: Some(&target.resolve), ops: wgpu::Operations { load: wgpu::LoadOp::Clear(wgpu::Color::TRANSPARENT), store: wgpu::StoreOp::Discard } })],
                depth_stencil_attachment: Some(wgpu::RenderPassDepthStencilAttachment { view: &target.depth, depth_ops: Some(wgpu::Operations { load: wgpu::LoadOp::Clear(1.0), store: wgpu::StoreOp::Discard }), stencil_ops: None }),
                timestamp_writes: None,
                occlusion_query_set: None,
                multiview_mask: None,
            });
            pass.set_pipeline(&self.model_pipe);
            pass.set_bind_group(0, &skin.bind, &[]);
            pass.set_vertex_buffer(0, vbuf.slice(..));
            pass.draw(0..built.body.len() as u32, 0..1);
            if let (Some(cbuf), Some(cape)) = (&cbuf, &job.model.cape) {
                pass.set_bind_group(0, &self.skins[&cape.key].bind, &[]);
                pass.set_vertex_buffer(0, cbuf.slice(..));
                pass.draw(0..built.cape.len() as u32, 0..1);
            }
            // opaque meshes, then see-through ones, then glows
            for (pipe, blend) in self.mesh_pipes.iter().zip([model3d::MeshBlend::Cutout, model3d::MeshBlend::Translucent, model3d::MeshBlend::Additive]) {
                let mut set = false;
                for (i, buf, n) in &mbufs {
                    let part = &job.model.meshes[*i];
                    if part.blend != blend {
                        continue;
                    }
                    if !set {
                        pass.set_pipeline(pipe);
                        set = true;
                    }
                    pass.set_bind_group(0, &self.skins[&part.texture.key].bind, &[]);
                    pass.set_vertex_buffer(0, buf.slice(..));
                    pass.draw(0..*n, 0..1);
                }
            }
        }
        self.model_targets.retain(|_, t| now - t.last_used < MODEL_KEEP);
        self.skins.retain(|_, s| now - s.last_used < MODEL_KEEP);
    }

    /// Render the frame recorded in `ui` into `view` (`size` physical px).
    pub fn render(&mut self, ui: &mut Ui, view: &wgpu::TextureView, size: (u32, u32)) {
        let frame: FrameData = ui.take_frame();
        self.ensure_targets(size);

        // images queued with Ui::upload_image / free_image
        for tex in ui.image_frees.drain(..) {
            if let Some(real) = self.remap.remove(&tex) {
                self.free_slots.push(real);
            }
        }
        for up in std::mem::take(&mut ui.image_uploads) {
            let real = self.create_texture(&up.rgba, up.w, up.h, wgpu::TextureFormat::Rgba8Unorm, 1);
            self.remap.insert(up.tex, real);
        }

        // icon atlas uploads
        for up in ui.icons.pending.drain(..) {
            self.queue.write_texture(
                wgpu::TexelCopyTextureInfo { texture: &self.textures[1].tex, mip_level: 0, origin: wgpu::Origin3d { x: up.x, y: up.y, z: 0 }, aspect: wgpu::TextureAspect::All },
                &up.data,
                wgpu::TexelCopyBufferLayout { offset: 0, bytes_per_row: Some(up.size), rows_per_image: Some(up.size) },
                wgpu::Extent3d { width: up.size, height: up.size, depth_or_array_layers: 1 },
            );
        }

        // gather instances: backdrop first, then each layer
        let mut all: Vec<Inst> = Vec::with_capacity(256);
        all.extend_from_slice(&frame.backdrop.insts);
        let mut bases = Vec::new();
        for l in &frame.layers {
            bases.push(all.len() as u32);
            all.extend_from_slice(&l.insts);
        }
        if all.len() > self.insts_cap {
            self.insts_cap = all.len().next_power_of_two();
            self.insts = self.device.create_buffer(&wgpu::BufferDescriptor { label: Some("insts"), size: (self.insts_cap * size_of::<Inst>()) as u64, usage: wgpu::BufferUsages::STORAGE | wgpu::BufferUsages::COPY_DST, mapped_at_creation: false });
        }
        if !all.is_empty() {
            self.queue.write_buffer(&self.insts, 0, bytemuck::cast_slice(&all));
        }
        self.queue.write_buffer(&self.globals, 0, bytemuck::bytes_of(&Globals { screen: [size.0 as f32, size.1 as f32], _pad: [0.0; 2] }));

        let scale = ui.scale();
        // backdrop cache key: its instances + scale + size
        let mut hasher = DefaultHasher::new();
        bytemuck::cast_slice::<Inst, u8>(&frame.backdrop.insts).hash(&mut hasher);
        size.hash(&mut hasher);
        scale.to_bits().hash(&mut hasher);
        let bhash = hasher.finish();
        let t = self.targets.as_mut().unwrap();
        let backdrop_dirty = t.backdrop_hash != bhash;
        t.backdrop_hash = bhash;

        if backdrop_dirty {
            // blur parameters scale with DPI (28 css px -> sigma 28 px; we blur at 1/4 res)
            let (w, h) = size;
            let (qw, qh) = ((w / 4).max(1) as f32, (h / 4).max(1) as f32);
            let sigma = (28.0 * scale / 4.0).max(1.0);
            let radius = (sigma * 3.0).ceil().min(63.0);
            self.queue.write_buffer(&t._bufs[0], 0, bytemuck::bytes_of(&BlurU { dir: [0.0; 2], texel: [1.0 / w as f32, 1.0 / h as f32], sigma: 1.0, radius: 1.0, _p: [0.0; 2] }));
            self.queue.write_buffer(&t._bufs[1], 0, bytemuck::bytes_of(&BlurU { dir: [1.0, 0.0], texel: [1.0 / qw, 1.0 / qh], sigma, radius, _p: [0.0; 2] }));
            self.queue.write_buffer(&t._bufs[2], 0, bytemuck::bytes_of(&BlurU { dir: [0.0, 1.0], texel: [1.0 / qw, 1.0 / qh], sigma, radius, _p: [0.0; 2] }));
        }

        // text: prepare one renderer per layer
        self.viewport.update(&self.queue, Resolution { width: size.0, height: size.1 });
        while self.text_renderers.len() < frame.layers.len() {
            self.text_renderers.push(TextRenderer::new(&mut self.atlas, &self.device, wgpu::MultisampleState::default(), None));
        }
        {
            let text = &mut ui.text;
            for (i, l) in frame.layers.iter().enumerate() {
                let areas: Vec<TextArea> = l
                    .texts
                    .iter()
                    .filter_map(|it| {
                        let e = text.cache.get(&it.key)?;
                        Some(TextArea {
                            buffer: &e.buffer,
                            left: it.x,
                            top: it.y,
                            scale: 1.0,
                            bounds: TextBounds { left: it.clip[0], top: it.clip[1], right: it.clip[2], bottom: it.clip[3] },
                            default_color: glyphon::Color::rgba(it.color[0], it.color[1], it.color[2], it.color[3]),
                            custom_glyphs: &[],
                        })
                    })
                    .collect();
                let _ = self.text_renderers[i].prepare(&self.device, &self.queue, &mut text.font_system, &mut self.atlas, &self.viewport, areas, &mut text.swash);
            }
        }

        let t = self.targets.as_ref().unwrap();
        let g0 = |blur_view: &wgpu::TextureView| {
            self.device.create_bind_group(&wgpu::BindGroupDescriptor {
                label: None,
                layout: &self.layout0,
                entries: &[
                    wgpu::BindGroupEntry { binding: 0, resource: self.globals.as_entire_binding() },
                    wgpu::BindGroupEntry { binding: 1, resource: wgpu::BindingResource::Sampler(&self.sampler) },
                    wgpu::BindGroupEntry { binding: 2, resource: wgpu::BindingResource::TextureView(blur_view) },
                    wgpu::BindGroupEntry { binding: 3, resource: self.insts.as_entire_binding() },
                ],
            })
        };
        let group0 = g0(&t.q1_view);
        let mut enc = self.device.create_command_encoder(&Default::default());
        let _ = &t;
        self.render_models(&mut enc, &frame.models);
        let t = self.targets.as_ref().unwrap();

        if backdrop_dirty {
            // 1. wallpaper into `bg`
            {
                let mut pass = enc.begin_render_pass(&wgpu::RenderPassDescriptor {
                    label: Some("backdrop"),
                    color_attachments: &[Some(wgpu::RenderPassColorAttachment { view: &t.bg_view, depth_slice: None, resolve_target: None, ops: wgpu::Operations { load: wgpu::LoadOp::Clear(CLEAR), store: wgpu::StoreOp::Store } })],
                    depth_stencil_attachment: None,
                    timestamp_writes: None,
                    occlusion_query_set: None,
                    multiview_mask: None,
                });
                pass.set_pipeline(&self.box_pipe);
                pass.set_bind_group(0, &group0, &[]);
                self.draw_cmds(&mut pass, &frame.backdrop, 0);
            }
            // 2. down 4x4 -> q1, horizontal q1 -> q2, vertical q2 -> q1
            let steps: [(&wgpu::RenderPipeline, &wgpu::BindGroup, &wgpu::TextureView); 3] = [(&self.down_pipe, &t.down, &t.q1_view), (&self.blur_pipe, &t.horiz, &t.q2_view), (&self.blur_pipe, &t.vert, &t.q1_view)];
            for (pipe, bg, dst) in steps {
                let mut pass = enc.begin_render_pass(&wgpu::RenderPassDescriptor {
                    label: Some("blur"),
                    color_attachments: &[Some(wgpu::RenderPassColorAttachment { view: dst, depth_slice: None, resolve_target: None, ops: wgpu::Operations { load: wgpu::LoadOp::Clear(wgpu::Color::BLACK), store: wgpu::StoreOp::Store } })],
                    depth_stencil_attachment: None,
                    timestamp_writes: None,
                    occlusion_query_set: None,
                    multiview_mask: None,
                });
                pass.set_pipeline(pipe);
                pass.set_bind_group(0, bg, &[]);
                pass.draw(0..3, 0..1);
            }
        }
        let _ = (&t.bg, &t.q2_view);

        // main pass
        {
            let mut pass = enc.begin_render_pass(&wgpu::RenderPassDescriptor {
                label: Some("main"),
                color_attachments: &[Some(wgpu::RenderPassColorAttachment { view, depth_slice: None, resolve_target: None, ops: wgpu::Operations { load: wgpu::LoadOp::Clear(CLEAR), store: wgpu::StoreOp::Store } })],
                depth_stencil_attachment: None,
                timestamp_writes: None,
                occlusion_query_set: None,
                multiview_mask: None,
            });
            pass.set_pipeline(&self.box_pipe);
            pass.set_bind_group(0, &group0, &[]);
            self.draw_cmds(&mut pass, &frame.backdrop, 0);
            for (i, l) in frame.layers.iter().enumerate() {
                pass.set_pipeline(&self.box_pipe);
                pass.set_bind_group(0, &group0, &[]);
                self.draw_cmds(&mut pass, l, bases[i]);
                if !l.texts.is_empty() {
                    let _ = self.text_renderers[i].render(&self.atlas, &self.viewport, &mut pass);
                }
            }
        }
        self.queue.submit(Some(enc.finish()));
        self.atlas.trim();
    }

    /// Render one frame off-screen without reading it back (used to step animations).
    pub fn render_discard(&mut self, ui: &mut Ui, w: u32, h: u32) {
        let tex = self.offscreen_texture(w, h);
        let view = tex.create_view(&Default::default());
        self.render(ui, &view, (w, h));
    }

    fn offscreen_texture(&mut self, w: u32, h: u32) -> wgpu::Texture {
        if let Some((t, sz)) = &self.offscreen
            && *sz == (w, h) {
                return t.clone();
            }
        let t = self.device.create_texture(&wgpu::TextureDescriptor {
            label: Some("offscreen"),
            size: wgpu::Extent3d { width: w, height: h, depth_or_array_layers: 1 },
            mip_level_count: 1,
            sample_count: 1,
            dimension: wgpu::TextureDimension::D2,
            format: FORMAT,
            usage: wgpu::TextureUsages::RENDER_ATTACHMENT | wgpu::TextureUsages::COPY_SRC,
            view_formats: &[],
        });
        self.offscreen = Some((t.clone(), (w, h)));
        t
    }

    /// Render one frame off-screen and return tightly packed RGBA8 pixels.
    pub fn render_to_rgba(&mut self, ui: &mut Ui, w: u32, h: u32) -> Vec<u8> {
        let tex = self.offscreen_texture(w, h);
        let view = tex.create_view(&Default::default());
        self.render(ui, &view, (w, h));
        let row = (w * 4).next_multiple_of(256);
        let buf = self.device.create_buffer(&wgpu::BufferDescriptor { label: None, size: (row * h) as u64, usage: wgpu::BufferUsages::COPY_DST | wgpu::BufferUsages::MAP_READ, mapped_at_creation: false });
        let mut enc = self.device.create_command_encoder(&Default::default());
        enc.copy_texture_to_buffer(
            wgpu::TexelCopyTextureInfo { texture: &tex, mip_level: 0, origin: wgpu::Origin3d::ZERO, aspect: wgpu::TextureAspect::All },
            wgpu::TexelCopyBufferInfo { buffer: &buf, layout: wgpu::TexelCopyBufferLayout { offset: 0, bytes_per_row: Some(row), rows_per_image: Some(h) } },
            wgpu::Extent3d { width: w, height: h, depth_or_array_layers: 1 },
        );
        self.queue.submit(Some(enc.finish()));
        let slice = buf.slice(..);
        slice.map_async(wgpu::MapMode::Read, |_| {});
        let _ = self.device.poll(wgpu::PollType::wait_indefinitely());
        let data = slice.get_mapped_range().expect("map");
        let mut out = vec![0u8; (w * h * 4) as usize];
        for y in 0..h as usize {
            let src = &data[y * row as usize..y * row as usize + (w * 4) as usize];
            let dst = &mut out[y * (w * 4) as usize..(y + 1) * (w * 4) as usize];
            for x in 0..w as usize {
                dst[x * 4] = src[x * 4 + 2];
                dst[x * 4 + 1] = src[x * 4 + 1];
                dst[x * 4 + 2] = src[x * 4];
                dst[x * 4 + 3] = 255;
            }
        }
        out
    }
}
