//! Text: system font loading, shaped-buffer cache, measuring and caret helpers.
use crate::geom::Color;
use glyphon::cosmic_text::{Ellipsize, EllipsizeHeightLimit, PlatformFallback};
use glyphon::{Attrs, Buffer, Family, FontSystem, Metrics, Shaping, SwashCache, Weight, Wrap, fontdb};
use std::collections::HashMap;
use std::hash::{DefaultHasher, Hash, Hasher};
use std::sync::Arc;
use unicode_script::Script;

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
    /// Wrap to at most this many lines, the last ending in an ellipsis; 0 for no limit.
    pub lines: u8,
    /// Line height in logical px; defaults to `size * 1.33` (`size * 1.5` when the UI language is Chinese,
    /// Japanese or Korean, whose glyphs fill the em box).
    pub line: Option<f32>,
}

impl TextStyle {
    pub fn new(size: f32, color: Color) -> Self {
        TextStyle { size, weight: 400, color, mono: false, align: Align::Left, valign: VAlign::Middle, spacing: 0.0, wrap: false, ellipsis: false, lines: 0, line: None }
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
    /// Wraps to at most `n` lines; a longer text ends in "…" on the last one.
    pub fn lines(mut self, n: u8) -> Self {
        self.wrap = true;
        self.lines = n;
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
    pub(crate) fn line_height(&self, cjk: bool) -> f32 {
        self.line.unwrap_or((self.size * if cjk { 1.5 } else { 1.33 }).round())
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
    /// The UI language's locale as the font system knows it ("en-US", "ja", "zh-CN", "ko").
    locale: String,
    /// Chinese, Japanese or Korean UI: taller default lines.
    cjk: bool,
    /// Which [`Cjk`] font sets were looked for (each is loaded once, the first time its script is drawn).
    cjk_tried: [bool; 3],
    /// Which [`FontRole`]s have a font from [`TextSys::add_font`] (by [`FontRole::slot`]).
    added: [bool; 4],
}

/// What a font the app adds at run time is for ([`TextSys::add_font`]).
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum FontRole {
    /// Draws this set's scripts (kana, Han for the UI language's set, Hangul) before the system's font for it.
    Cjk(Cjk),
    /// A last fallback: after the UI font and the system's own fallback fonts.
    Fallback,
}

impl FontRole {
    fn slot(self) -> usize {
        match self {
            FontRole::Cjk(c) => c.index(),
            FontRole::Fallback => 3,
        }
    }
    /// A family name only the added font answers to, so a system font of the same name never stands in for it.
    fn alias(self) -> &'static str {
        ["Jello Added Japanese", "Jello Added Chinese", "Jello Added Korean", "Jello Added Fallback"][self.slot()]
    }
}

/// The platform's fallback lists with the added fonts in front: a set's font goes first for its scripts (Han follows
/// the UI language, as the platform's own list does: Japanese for "ja", Korean for "ko", Chinese otherwise) and
/// the fallback font last in the common list. With nothing added it is the platform's list unchanged.
struct Fallbacks {
    platform: PlatformFallback,
    han: Vec<&'static str>,
    kana: Vec<&'static str>,
    hangul: Vec<&'static str>,
    common: Vec<&'static str>,
}

impl Fallbacks {
    fn new(locale: &str, added: [bool; 4]) -> Self {
        use glyphon::cosmic_text::Fallback as _;
        let platform = PlatformFallback;
        let with = |role: FontRole, list: &[&'static str]| -> Vec<&'static str> {
            let mut v = Vec::with_capacity(list.len() + 1);
            if added[role.slot()] {
                v.push(role.alias());
            }
            v.extend_from_slice(list);
            v
        };
        let han_set = Cjk::for_locale(locale).unwrap_or(Cjk::Chinese);
        let han = with(FontRole::Cjk(han_set), platform.script_fallback(Script::Han, locale));
        let kana = with(FontRole::Cjk(Cjk::Japanese), platform.script_fallback(Script::Hiragana, locale));
        let hangul = with(FontRole::Cjk(Cjk::Korean), platform.script_fallback(Script::Hangul, locale));
        let mut common = platform.common_fallback().to_vec();
        if added[FontRole::Fallback.slot()] {
            common.push(FontRole::Fallback.alias());
        }
        Fallbacks { platform, han, kana, hangul, common }
    }
}

impl glyphon::cosmic_text::Fallback for Fallbacks {
    fn common_fallback(&self) -> &[&'static str] {
        &self.common
    }
    fn forbidden_fallback(&self) -> &[&'static str] {
        self.platform.forbidden_fallback()
    }
    fn script_fallback(&self, script: Script, locale: &str) -> &[&'static str] {
        match script {
            Script::Han => &self.han,
            Script::Hiragana | Script::Katakana => &self.kana,
            Script::Hangul => &self.hangul,
            _ => self.platform.script_fallback(script, locale),
        }
    }
}

/// The CJK font sets, loaded lazily (board L4): no CJK font is loaded until a CJK character is drawn.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Cjk {
    Japanese,
    Chinese,
    Korean,
}

impl Cjk {
    fn index(self) -> usize {
        self as usize
    }
    /// The set a UI locale wants for Han characters.
    pub fn for_locale(locale: &str) -> Option<Cjk> {
        match locale.split('-').next().unwrap_or("") {
            "ja" => Some(Cjk::Japanese),
            "zh" => Some(Cjk::Chinese),
            "ko" => Some(Cjk::Korean),
            _ => None,
        }
    }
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
        let exact = |name: &str| db.faces().find(|f| f.families.iter().any(|(n, _)| n == name)).map(|f| f.families[0].0.clone());
        // Linux: the usual desktop UI fonts, by exact name ("Noto Sans" must not pick "Noto Sans Mono")
        let linux = if cfg!(any(windows, target_os = "macos")) { None } else { ["Noto Sans", "Inter", "Cantarell", "Ubuntu", "DejaVu Sans"].iter().find_map(|n| exact(n)) };
        let sans = linux
            .or_else(|| ["Segoe UI Variable", "Segoe UI", "SF Pro", ".SF NS", "Helvetica Neue", "Inter", "Arial"].iter().find_map(|n| family_of(n, false)))
            .unwrap_or_else(|| "Arial".into());
        let mono = ["Cascadia Mono", "Consolas", "SF Mono", "Menlo", "Courier New"]
            .iter()
            .find_map(|n| family_of(n, true))
            .unwrap_or_else(|| "Courier New".into());
        db.set_sans_serif_family(sans.clone());
        db.set_monospace_family(mono.clone());
        let added = [false; 4];
        let font_system = FontSystem::new_with_locale_and_db_and_fallback("en-US".to_string(), db, Fallbacks::new("en-US", added));
        TextSys { font_system, swash: SwashCache::new(), cache: HashMap::new(), frame: 0, sans_name: sans, mono_name: mono, locale: "en-US".into(), cjk: false, cjk_tried: [false; 3], added }
    }

    /// Use the UI language's locale ("en-US", "ja", "zh-CN", "ko"): it decides which shapes shared Han
    /// characters get, and Chinese, Japanese and Korean get taller lines. Cheap when nothing changes.
    pub fn set_locale(&mut self, locale: &str) {
        if self.locale == locale {
            return;
        }
        let wants = Cjk::for_locale(locale);
        if let Some(c) = wants {
            self.load_cjk(c);
        }
        self.locale = locale.to_string();
        self.rebuild();
        self.cjk = wants.is_some();
    }

    /// A new font system over the same fonts, for the locale and the added fonts (the fallback lists are fixed when
    /// a font system is made). Shaped text is dropped.
    fn rebuild(&mut self) {
        let empty = FontSystem::new_with_locale_and_db(String::new(), fontdb::Database::new());
        let (_, db) = std::mem::replace(&mut self.font_system, empty).into_locale_and_db();
        self.font_system = FontSystem::new_with_locale_and_db_and_fallback(self.locale.clone(), db, Fallbacks::new(&self.locale, self.added));
        self.cache.clear();
    }

    /// Use the font in `data` for `role` from now on (one font per role; later ones are ignored). A variable font is
    /// drawn at the weight each text asks for: its `wght` axis is set for shaping and drawing alike, so a font whose
    /// default is Thin still draws 400 as Regular. False when the data is no font or the role has one already.
    pub fn add_font(&mut self, role: FontRole, data: Vec<u8>) -> bool {
        if self.added[role.slot()] {
            return false;
        }
        let db = self.font_system.db_mut();
        let ids = db.load_font_source(fontdb::Source::Binary(Arc::new(data)));
        if ids.is_empty() {
            return false;
        }
        for id in ids {
            let Some(mut face) = db.face(id).cloned() else { continue };
            db.remove_face(id);
            face.families.push((role.alias().to_string(), fontdb::Language::English_UnitedStates));
            db.push_face_info(face);
        }
        self.added[role.slot()] = true;
        self.rebuild();
        true
    }

    /// True when a font for `c` is loaded (Linux without Noto Sans CJK has none: the picker says which package).
    pub fn has_cjk(&mut self, c: Cjk) -> bool {
        self.load_cjk(c);
        let names: &[&str] = match c {
            Cjk::Japanese => &["Yu Gothic", "Meiryo", "MS Gothic", "Hiragino", "ヒラギノ", "Noto Sans CJK JP", "Noto Sans JP", "Source Han Sans", "IPAGothic", "IPAexGothic", "TakaoGothic", "VL Gothic", "Droid Sans Fallback"],
            Cjk::Chinese => &["Microsoft YaHei", "SimSun", "PingFang", "Hiragino Sans GB", "Heiti", "Noto Sans CJK SC", "Noto Sans SC", "Source Han Sans", "WenQuanYi", "Droid Sans Fallback"],
            Cjk::Korean => &["Malgun Gothic", "Gulim", "Apple SD Gothic Neo", "Noto Sans CJK KR", "Noto Sans KR", "Source Han Sans", "NanumGothic", "UnDotum"],
        };
        self.font_system.db().faces().any(|f| f.families.iter().any(|(n, _)| names.iter().any(|w| n.contains(w))))
    }

    /// Load the font files for `c`, once. Linux has every system font loaded already.
    fn load_cjk(&mut self, c: Cjk) {
        if std::mem::replace(&mut self.cjk_tried[c.index()], true) {
            return;
        }
        let db = self.font_system.db_mut();
        for group in cjk_font_files(c) {
            let mut any = false;
            for path in group {
                if std::path::Path::new(&path).exists() && db.load_font_file(&path).is_ok() {
                    any = true;
                }
            }
            // the first group found is enough; later groups are for systems without it
            if any {
                break;
            }
        }
        #[cfg(windows)]
        if c == Cjk::Japanese {
            answer_as(db, "Yu Gothic UI", "Yu Gothic");
        }
    }

    /// The CJK sets `text` needs: kana is Japanese, Hangul Korean, and Han the UI language's set, with the
    /// Chinese one too, which covers the most Han characters (a Japanese UI still names 简体中文 in the picker).
    fn need_cjk(&self, text: &str) -> [bool; 3] {
        let mut need = [false; 3];
        for ch in text.chars() {
            let u = ch as u32;
            if u < 0x1100 {
                continue;
            }
            match u {
                0x3040..=0x30ff | 0x31f0..=0x31ff | 0xff66..=0xff9f => need[Cjk::Japanese.index()] = true,
                0x1100..=0x11ff | 0x3130..=0x318f | 0xac00..=0xd7af => need[Cjk::Korean.index()] = true,
                0x3000..=0x303f | 0x3400..=0x4dbf | 0x4e00..=0x9fff | 0xf900..=0xfaff | 0xff00..=0xff65 | 0x20000..=0x3134f => {
                    if let Some(c) = Cjk::for_locale(&self.locale) {
                        need[c.index()] = true;
                    }
                    need[Cjk::Chinese.index()] = true;
                }
                _ => {}
            }
        }
        need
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
        (st.size.to_bits(), st.weight, st.mono, st.spacing.to_bits(), st.wrap, st.ellipsis, st.lines, st.line.map(f32::to_bits), scale.to_bits(), if bounded { max_w.round() as i32 } else { 0 })
            .hash(&mut h);
        let key = h.finish();
        if let Some(e) = self.cache.get_mut(&key) {
            e.used = self.frame;
            return (key, e.w, e.h);
        }
        let need = self.need_cjk(text);
        for c in [Cjk::Japanese, Cjk::Chinese, Cjk::Korean] {
            if need[c.index()] && !self.cjk_tried[c.index()] {
                self.load_cjk(c);
            }
        }
        let line_h = st.line_height(self.cjk);
        let fs = &mut self.font_system;
        let px = st.size * scale;
        let mut buffer = Buffer::new(fs, Metrics::new(px, line_h * scale));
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
        // a line limit cuts only text that passes it: the text is shortened at the end of its last allowed line,
        // a character at a time, until it fits with "…" (text that fits wraps exactly as without the limit)
        let n = st.lines as usize;
        if n > 0 && buffer.layout_runs().count() > n {
            let end = buffer.layout_runs().nth(n - 1).and_then(|r| r.glyphs.last().map(|g| g.end)).unwrap_or(text.len());
            let mut cut = text[..end].trim_end().to_string();
            loop {
                buffer.set_text(&format!("{cut}…"), &attrs, Shaping::Advanced, None);
                buffer.shape_until_scroll(fs, false);
                if buffer.layout_runs().count() <= n || cut.is_empty() {
                    break;
                }
                cut.pop();
                cut.truncate(cut.trim_end().len());
            }
        }
        let (mut w, mut hh) = (0.0f32, 0.0f32);
        for run in buffer.layout_runs() {
            w = w.max(run.line_w);
            hh = hh.max(run.line_top + run.line_height);
        }
        if hh == 0.0 {
            hh = line_h * scale;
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

/// CJK font files by system, in groups: the first group that exists is loaded (Windows: Yu Gothic, else Meiryo
/// and MS Gothic). macOS 12+ keeps PingFang in the asset store, so Hiragino Sans GB and Heiti follow it.
fn cjk_font_files(c: Cjk) -> Vec<Vec<String>> {
    #[cfg(windows)]
    {
        let dir = std::env::var("WINDIR").unwrap_or_else(|_| "C:\\Windows".into()) + "\\Fonts\\";
        let g = |names: &[&str]| names.iter().map(|f| format!("{dir}{f}")).collect::<Vec<_>>();
        match c {
            Cjk::Japanese => vec![g(&["YuGothR.ttc", "YuGothM.ttc", "YuGothB.ttc"]), g(&["meiryo.ttc", "meiryob.ttc", "msgothic.ttc"])],
            Cjk::Chinese => vec![g(&["msyh.ttc", "msyhbd.ttc"]), g(&["simsun.ttc"])],
            Cjk::Korean => vec![g(&["malgun.ttf", "malgunbd.ttf"]), g(&["gulim.ttc"])],
        }
    }
    #[cfg(target_os = "macos")]
    {
        let g = |names: &[&str]| names.iter().map(|f| format!("/System/Library/Fonts/{f}")).collect::<Vec<_>>();
        match c {
            Cjk::Japanese => vec![g(&["ヒラギノ角ゴシック W3.ttc", "ヒラギノ角ゴシック W6.ttc"])],
            Cjk::Chinese => {
                let mut first = g(&["PingFang.ttc"]);
                first.extend(find_files("/System/Library/AssetsV2", "PingFang.ttc", 4));
                first.extend(g(&["Hiragino Sans GB.ttc", "STHeiti Light.ttc", "STHeiti Medium.ttc"]));
                vec![first]
            }
            Cjk::Korean => vec![g(&["AppleSDGothicNeo.ttc"])],
        }
    }
    #[cfg(not(any(windows, target_os = "macos")))]
    {
        let _ = c;
        Vec::new()
    }
}

/// Windows falls back to "Yu Gothic" for Japanese. Its UI cut in the same files, "Yu Gothic UI", is closer to
/// the Jello font (Helvetica Neue): heavier strokes at the same weight and tighter kana. The UI cut's faces
/// answer to the name the fallback asks for, and the other cut's faces go.
#[cfg(windows)]
fn answer_as(db: &mut fontdb::Database, ui: &str, name: &str) {
    let named = |f: &fontdb::FaceInfo, n: &str| f.families.iter().any(|(x, _)| x == n);
    let cut: Vec<fontdb::FaceInfo> = db.faces().filter(|f| named(f, ui)).cloned().collect();
    if cut.is_empty() {
        return;
    }
    let old: Vec<fontdb::ID> = db.faces().filter(|f| named(f, name)).map(|f| f.id).collect();
    for id in old {
        db.remove_face(id);
    }
    for mut f in cut {
        f.families = vec![(name.to_string(), fontdb::Language::English_UnitedStates)];
        db.push_face_info(f);
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use glyphon::cosmic_text::Fallback as _;

    const JP: &str = "Jello Added Japanese";
    const SC: &str = "Jello Added Chinese";

    #[test]
    fn nothing_added_keeps_the_platform_lists() {
        let p = PlatformFallback;
        for locale in ["en-US", "ja", "zh-CN", "pl-PL"] {
            let f = Fallbacks::new(locale, [false; 4]);
            for s in [Script::Han, Script::Hiragana, Script::Katakana, Script::Hangul, Script::Cyrillic, Script::Latin, Script::Thai] {
                assert_eq!(f.script_fallback(s, locale), p.script_fallback(s, locale), "{locale} {s:?}");
            }
            assert_eq!(f.common_fallback(), p.common_fallback());
            assert_eq!(f.forbidden_fallback(), p.forbidden_fallback());
        }
    }

    #[test]
    fn an_added_set_goes_first_for_its_scripts_and_the_ui_language_keeps_han() {
        let p = PlatformFallback;
        let both = [true, true, false, false];
        let ja = Fallbacks::new("ja", both);
        // Japanese UI: the Japanese font first for Han and kana, then the system's
        assert_eq!(ja.script_fallback(Script::Han, "ja")[0], JP);
        assert_eq!(&ja.script_fallback(Script::Han, "ja")[1..], p.script_fallback(Script::Han, "ja"));
        assert_eq!(ja.script_fallback(Script::Katakana, "ja")[0], JP);
        let zh = Fallbacks::new("zh-CN", both);
        // Chinese UI: the Chinese font first for Han; kana still Japanese
        assert_eq!(zh.script_fallback(Script::Han, "zh-CN")[0], SC);
        assert!(!zh.script_fallback(Script::Han, "zh-CN").contains(&JP));
        assert_eq!(zh.script_fallback(Script::Hiragana, "zh-CN")[0], JP);
        // Hangul has nothing added
        assert_eq!(zh.script_fallback(Script::Hangul, "zh-CN"), p.script_fallback(Script::Hangul, "zh-CN"));
        // only the Japanese font: a Chinese UI's Han stays with the system
        let only_jp = Fallbacks::new("zh-CN", [true, false, false, false]);
        assert_eq!(only_jp.script_fallback(Script::Han, "zh-CN"), p.script_fallback(Script::Han, "zh-CN"));
    }

    #[test]
    fn the_fallback_font_comes_after_the_platforms_own() {
        let p = PlatformFallback;
        let f = Fallbacks::new("ru-RU", [false, false, false, true]);
        let common = f.common_fallback();
        assert_eq!(common.last(), Some(&"Jello Added Fallback"));
        assert_eq!(&common[..common.len() - 1], p.common_fallback());
        assert_eq!(f.script_fallback(Script::Cyrillic, "ru-RU"), p.script_fallback(Script::Cyrillic, "ru-RU"));
    }

    #[test]
    fn data_that_is_no_font_is_refused() {
        let mut t = TextSys::new();
        assert!(!t.add_font(FontRole::Cjk(Cjk::Japanese), b"not a font".to_vec()));
        assert!(!t.added.iter().any(|a| *a));
    }

    /// The upstream font files, from `JELLO_TEST_FONT_DIR` (a folder holding `NotoSansJP[wght].ttf`,
    /// `NotoSansSC[wght].ttf` and `Inter[opsz,wght].ttf`). Without it the render checks are skipped.
    fn font(file: &str) -> Option<Vec<u8>> {
        let dir = std::env::var_os("JELLO_TEST_FONT_DIR")?;
        Some(std::fs::read(std::path::Path::new(&dir).join(file)).unwrap_or_else(|e| panic!("{file}: {e}")))
    }

    /// Shapes and draws `text` like a frame does: (the family of each glyph's face, the ink, the width).
    fn draw(t: &mut TextSys, text: &str, weight: u16) -> (Vec<String>, f32, f32) {
        let st = TextStyle::new(24.0, Color::WHITE).weight(weight);
        let (key, w, _) = t.layout(text, &st, 1.0, 0.0);
        let glyphs: Vec<_> = t.cache[&key].buffer.layout_runs().flat_map(|r| r.glyphs.to_vec()).collect();
        let (mut families, mut ink) = (Vec::new(), 0.0f32);
        for g in glyphs {
            let face = t.font_system.db().face(g.font_id).expect("face");
            families.push(face.families[0].0.clone());
            let img = t.swash.get_image_uncached(&mut t.font_system, g.physical((0.0, 0.0), 1.0).cache_key).expect("glyph image");
            ink += img.data.iter().map(|&a| a as f32 / 255.0).sum::<f32>();
        }
        (families, ink, w)
    }

    #[test]
    fn an_added_cjk_font_draws_at_the_weight_asked_for() {
        let (Some(jp), Some(sc)) = (font("NotoSansJP[wght].ttf"), font("NotoSansSC[wght].ttf")) else {
            eprintln!("skipped: JELLO_TEST_FONT_DIR is not set");
            return;
        };
        let mut t = TextSys::new();
        t.set_locale("ja");
        assert!(t.add_font(FontRole::Cjk(Cjk::Japanese), jp.clone()));
        assert!(!t.add_font(FontRole::Cjk(Cjk::Japanese), jp), "one font per role");
        let text = "日本語のテキスト";
        let (fams, thin, w100) = draw(&mut t, text, 100);
        assert!(fams.iter().all(|f| f == "Noto Sans JP"), "{fams:?}");
        let (_, regular, w400) = draw(&mut t, text, 400);
        let (_, semibold, _) = draw(&mut t, text, 600);
        let (_, bold, _) = draw(&mut t, text, 700);
        eprintln!("Noto Sans JP ink for {text:?}: 100 → {thin:.0}, 400 → {regular:.0}, 600 → {semibold:.0}, 700 → {bold:.0}; width {w100} / {w400}");
        // the file's default is Thin (100): 400 must not come out Thin
        assert!(regular > thin * 1.5, "{thin} {regular}");
        assert!(semibold > regular * 1.15 && bold > semibold, "{regular} {semibold} {bold}");

        // Chinese next to it: the Japanese UI keeps Japanese first for Han, the Chinese UI Chinese
        assert!(t.add_font(FontRole::Cjk(Cjk::Chinese), sc));
        let (fams, _, _) = draw(&mut t, "日本", 400);
        assert!(fams.iter().all(|f| f == "Noto Sans JP"), "{fams:?}");
        t.set_locale("zh-CN");
        let (fams, thin, _) = draw(&mut t, "简体中文", 100);
        assert!(fams.iter().all(|f| f == "Noto Sans SC"), "{fams:?}");
        let (_, regular, _) = draw(&mut t, "简体中文", 400);
        eprintln!("Noto Sans SC ink for \"简体中文\": 100 → {thin:.0}, 400 → {regular:.0}");
        assert!(regular > thin * 1.5, "{thin} {regular}");
    }

    #[test]
    fn a_variable_latin_font_gets_its_advances_at_the_weight_asked_for() {
        let Some(inter) = font("Inter[opsz,wght].ttf") else {
            eprintln!("skipped: JELLO_TEST_FONT_DIR is not set");
            return;
        };
        // Inter alone, so every glyph is Inter's
        let mut db = fontdb::Database::new();
        db.load_font_data(inter);
        db.set_sans_serif_family("Inter");
        let mut t = TextSys::new();
        t.font_system = FontSystem::new_with_locale_and_db_and_fallback("pl-PL".into(), db, Fallbacks::new("pl-PL", [false; 4]));
        let text = "Zażółć gęślą jaźń. Съешь же ещё";
        let (fams, ink400, w400) = draw(&mut t, text, 400);
        assert!(fams.iter().all(|f| f == "Inter"), "{fams:?}");
        let (_, ink700, w700) = draw(&mut t, text, 700);
        let (_, _, w900) = draw(&mut t, text, 900);
        eprintln!("Inter: width 400 → {w400:.1}, 700 → {w700:.1}, 900 → {w900:.1}; ink {ink400:.0} → {ink700:.0}");
        // with the default instance's advances the widths would be equal
        assert!(w700 > w400 + 2.0 && w900 > w700 + 2.0, "bold advances are wider: {w400} {w700} {w900}");
        assert!(ink700 > ink400 * 1.3, "{ink400} {ink700}");
    }
}

/// Files named `name` under `dir`, at most `depth` folders down.
#[cfg(target_os = "macos")]
fn find_files(dir: &str, name: &str, depth: u32) -> Vec<String> {
    let mut out = Vec::new();
    let Ok(rd) = std::fs::read_dir(dir) else { return out };
    for e in rd.flatten() {
        let p = e.path();
        if p.is_dir() && depth > 0 {
            out.extend(find_files(&p.to_string_lossy(), name, depth - 1));
        } else if p.file_name().is_some_and(|f| f == name) {
            out.push(p.to_string_lossy().into_owned());
        }
    }
    out
}
