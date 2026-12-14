//! Text: system font loading, shaped-buffer cache, measuring and caret helpers.
use crate::geom::Color;
use glyphon::cosmic_text::{Ellipsize, EllipsizeHeightLimit};
use glyphon::{Attrs, Buffer, Family, FontSystem, Metrics, Shaping, SwashCache, Weight, Wrap, fontdb};
use std::collections::HashMap;
use std::hash::{DefaultHasher, Hash, Hasher};

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Align {
    Left,
    Center,
    Right,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum VAlign {
    Top,
    Middle,
}

/// How a piece of text looks. Sizes are CSS-like logical pixels.
#[derive(Clone, Copy, Debug)]
pub struct TextStyle {
    pub size: f32,
    pub weight: u16,
    pub color: Color,
    pub mono: bool,
    pub align: Align,
    pub valign: VAlign,
    /// Extra letter spacing in logical px (CSS `letter-spacing`).
    pub spacing: f32,
    /// Wrap inside the rect width.
    pub wrap: bool,
    /// Clip with an ellipsis instead of overflowing (single line).
    pub ellipsis: bool,
    /// Line height in logical px; defaults to `size * 1.33`.
    pub line: Option<f32>,
}

impl TextStyle {
    pub fn new(size: f32, color: Color) -> Self {
        TextStyle { size, weight: 400, color, mono: false, align: Align::Left, valign: VAlign::Middle, spacing: 0.0, wrap: false, ellipsis: false, line: None }
    }
    pub fn weight(mut self, w: u16) -> Self {
        self.weight = w;
        self
    }
    pub fn mono(mut self) -> Self {
        self.mono = true;
        self
    }
    pub fn align(mut self, a: Align) -> Self {
        self.align = a;
        self
    }
    pub fn top(mut self) -> Self {
        self.valign = VAlign::Top;
        self
    }
    pub fn spacing(mut self, px: f32) -> Self {
        self.spacing = px;
        self
    }
    pub fn wrap(mut self) -> Self {
        self.wrap = true;
        self
    }
    pub fn ellipsis(mut self) -> Self {
        self.ellipsis = true;
        self
    }
    pub fn line(mut self, px: f32) -> Self {
        self.line = Some(px);
        self
    }
    pub fn color(mut self, c: Color) -> Self {
        self.color = c;
        self
    }
    pub(crate) fn line_height(&self) -> f32 {
        self.line.unwrap_or((self.size * 1.33).round())
    }
}

pub(crate) struct Entry {
    pub buffer: Buffer,
    pub w: f32,
    pub h: f32,
    used: u64,
}

pub struct TextSys {
    pub(crate) font_system: FontSystem,
    pub(crate) swash: SwashCache,
    pub(crate) cache: HashMap<u64, Entry>,
    frame: u64,
    /// Name of the UI font actually loaded, for diagnostics.
    pub sans_name: String,
    pub mono_name: String,
}

impl TextSys {
    pub fn new() -> Self {
        let mut db = fontdb::Database::new();
        let mut loaded = 0;
        for path in platform_font_files() {
            if std::path::Path::new(&path).exists() && db.load_font_file(&path).is_ok() {
                loaded += 1;
            }
        }
        if loaded == 0 {
            db.load_system_fonts();
        }
        let family_of = |needle: &str, mono: bool| -> Option<String> {
            db.faces()
                .find(|f| f.families.iter().any(|(n, _)| n.contains(needle)) && (!mono || f.monospaced))
                .map(|f| f.families[0].0.clone())
        };
        let sans = ["Segoe UI Variable", "Segoe UI", "SF Pro", ".SF NS", "Helvetica Neue", "Inter", "Arial"]
            .iter()
            .find_map(|n| family_of(n, false))
            .unwrap_or_else(|| "Arial".into());
        let mono = ["Cascadia Mono", "Consolas", "SF Mono", "Menlo", "Courier New"]
            .iter()
            .find_map(|n| family_of(n, true))
            .unwrap_or_else(|| "Courier New".into());
        db.set_sans_serif_family(sans.clone());
        db.set_monospace_family(mono.clone());
        let font_system = FontSystem::new_with_locale_and_db("en-US".to_string(), db);
        TextSys { font_system, swash: SwashCache::new(), cache: HashMap::new(), frame: 0, sans_name: sans, mono_name: mono }
    }

    pub(crate) fn begin_frame(&mut self) {
        self.frame += 1;
        if self.frame.is_multiple_of(300) {
            let f = self.frame;
            self.cache.retain(|_, e| f - e.used < 300);
        }
    }

    /// Shape (or fetch) `text`. `scale` is the device scale; sizes in the result are physical px.
    /// `max_w` (logical) is used when the style wraps or ellipsizes.
    pub(crate) fn layout(&mut self, text: &str, st: &TextStyle, scale: f32, max_w: f32) -> (u64, f32, f32) {
        let bounded = st.wrap || st.ellipsis;
        let mut h = DefaultHasher::new();
        text.hash(&mut h);
        (st.size.to_bits(), st.weight, st.mono, st.spacing.to_bits(), st.wrap, st.ellipsis, st.line.map(f32::to_bits), scale.to_bits(), if bounded { max_w.round() as i32 } else { 0 })
            .hash(&mut h);
        let key = h.finish();
        if let Some(e) = self.cache.get_mut(&key) {
            e.used = self.frame;
            return (key, e.w, e.h);
        }
        let fs = &mut self.font_system;
        let px = st.size * scale;
        let mut buffer = Buffer::new(fs, Metrics::new(px, st.line_height() * scale));
        let mut attrs = Attrs::new().family(if st.mono { Family::Monospace } else { Family::SansSerif }).weight(Weight(st.weight));
        if st.spacing != 0.0 {
            attrs = attrs.letter_spacing(st.spacing / st.size);
        }
        buffer.set_wrap(if st.wrap { Wrap::WordOrGlyph } else { Wrap::None });
        buffer.set_size(if bounded { Some(max_w * scale) } else { None }, None);
        if st.ellipsis {
            buffer.set_ellipsize(Ellipsize::End(EllipsizeHeightLimit::Lines(1)));
        }
        buffer.set_text(text, &attrs, Shaping::Advanced, None);
        buffer.shape_until_scroll(fs, false);
        let (mut w, mut hh) = (0.0f32, 0.0f32);
        for run in buffer.layout_runs() {
            w = w.max(run.line_w);
            hh = hh.max(run.line_top + run.line_height);
        }
        if hh == 0.0 {
            hh = st.line_height() * scale;
        }
        self.cache.insert(key, Entry { buffer, w, h: hh, used: self.frame });
        (key, w, hh)
    }

    /// Width in logical px of one line of `text`.
    pub fn measure(&mut self, text: &str, st: &TextStyle, scale: f32) -> f32 {
        self.layout(text, st, scale, 0.0).1 / scale
    }

    /// x offset (logical px) of the caret before byte `idx` in single-line text.
    pub fn caret_x(&mut self, text: &str, st: &TextStyle, scale: f32, idx: usize) -> f32 {
        let (key, w, _) = self.layout(text, st, scale, 0.0);
        let e = &self.cache[&key];
        if let Some(run) = e.buffer.layout_runs().next() {
            for g in run.glyphs {
                if g.start >= idx {
                    return g.x / scale;
                }
            }
        }
        w / scale
    }

    /// Byte index closest to logical x in single-line text.
    pub fn index_at(&mut self, text: &str, st: &TextStyle, scale: f32, x: f32) -> usize {
        let (key, _, h) = self.layout(text, st, scale, 0.0);
        let e = &self.cache[&key];
        match e.buffer.hit(x * scale, h * 0.5) {
            Some(c) => c.index.min(text.len()),
            None => text.len(),
        }
    }
}

impl Default for TextSys {
    fn default() -> Self {
        Self::new()
    }
}

fn platform_font_files() -> Vec<String> {
    #[cfg(windows)]
    {
        let dir = std::env::var("WINDIR").unwrap_or_else(|_| "C:\\Windows".into()) + "\\Fonts\\";
        ["SegUIVar.ttf", "segoeui.ttf", "seguisb.ttf", "segoeuib.ttf", "CascadiaMono.ttf", "consola.ttf", "seguisym.ttf", "arial.ttf"].iter().map(|f| format!("{dir}{f}")).collect()
    }
    #[cfg(target_os = "macos")]
    {
        ["/System/Library/Fonts/SFNS.ttf", "/System/Library/Fonts/SFNSMono.ttf", "/System/Library/Fonts/Helvetica.ttc", "/System/Library/Fonts/Menlo.ttc"].iter().map(|s| s.to_string()).collect()
    }
    #[cfg(not(any(windows, target_os = "macos")))]
    {
        Vec::new()
    }
}
