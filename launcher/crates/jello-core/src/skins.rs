use std::fs;
use std::path::{Path, PathBuf};

use serde::{Deserialize, Serialize};

use crate::error::{Error, IoContext, Result};
use crate::fsutil::{load_tolerant, move_to_trash, now_ms, slug, write_atomic, write_json_atomic};
use crate::paths::Paths;
use crate::t;

const MAX_SKIN_BYTES: u64 = 1024 * 1024;
const NAME_MAX_CHARS: usize = 32;

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum SkinModel {
    /// "Classic arms" (4 px wide).
    #[default]
    Classic,
    /// "Slim arms" (3 px wide).
    Slim,
}

#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct Skin {
    /// File stem of `skins/<id>.png`.
    pub id: String,
    pub name: String,
    pub model: SkinModel,
    pub added_ms: i64,
}

#[derive(Default, Serialize, Deserialize)]
#[serde(default)]
struct Index {
    selected: Option<String>,
    skins: Vec<Skin>,
}

/// Skin PNGs in `skins/` with a name and Classic/Slim, plus the selected ("Worn") skin.
/// The index is `skins/library.json`.
pub struct SkinLibrary {
    paths: Paths,
    index: Index,
}

impl SkinLibrary {
    /// Load the library. Entries whose PNG is missing are dropped.
    pub fn open(paths: &Paths) -> Result<Self> {
        let dir = paths.skins_dir();
        fs::create_dir_all(&dir).at(&dir)?;
        let mut index: Index = load_tolerant(&dir.join("library.json"));
        index
            .skins
            .retain(|s| !s.id.is_empty() && dir.join(format!("{}.png", s.id)).is_file());
        if index
            .selected
            .as_ref()
            .is_some_and(|id| !index.skins.iter().any(|s| &s.id == id))
        {
            index.selected = None;
        }
        Ok(SkinLibrary {
            paths: paths.clone(),
            index,
        })
    }

    fn save(&self) -> Result<()> {
        write_json_atomic(&self.paths.skins_dir().join("library.json"), &self.index)
    }

    /// In the order they were added.
    pub fn list(&self) -> &[Skin] {
        &self.index.skins
    }

    pub fn get(&self, id: &str) -> Option<&Skin> {
        self.index.skins.iter().find(|s| s.id == id)
    }

    pub fn selected(&self) -> Option<&Skin> {
        self.index.selected.as_deref().and_then(|id| self.get(id))
    }

    pub fn png_path(&self, id: &str) -> PathBuf {
        self.paths.skins_dir().join(format!("{id}.png"))
    }

    /// "Add from file". `name` defaults to the file name without `.png`.
    pub fn import_file(&mut self, src: &Path, name: Option<&str>, model: SkinModel) -> Result<&Skin> {
        let meta = fs::metadata(src).at(src)?;
        if meta.len() > MAX_SKIN_BYTES {
            return Err(Error::Invalid(t!("skins.error.too_big").into()));
        }
        let bytes = fs::read(src).at(src)?;
        let default_name = src
            .file_stem()
            .map(|s| s.to_string_lossy().into_owned())
            .unwrap_or_default();
        self.import_bytes(&bytes, name.unwrap_or(&default_name), model)
    }

    /// Add a skin from PNG data (also used for "Copy a player's skin"). Only 64x64 and
    /// 64x32 PNGs are accepted.
    pub fn import_bytes(&mut self, png: &[u8], name: &str, model: SkinModel) -> Result<&Skin> {
        validate_skin_png(png)?;
        let name = clean_name(name)?;
        let id = self.fresh_id(&name);
        write_atomic(&self.png_path(&id), png)?;
        self.index.skins.push(Skin {
            id,
            name,
            model,
            added_ms: now_ms(),
        });
        self.save()?;
        Ok(self.index.skins.last().expect("just pushed"))
    }

    pub fn rename(&mut self, id: &str, name: &str) -> Result<()> {
        let name = clean_name(name)?;
        self.skin_mut(id)?.name = name;
        self.save()
    }

    pub fn set_model(&mut self, id: &str, model: SkinModel) -> Result<()> {
        self.skin_mut(id)?.model = model;
        self.save()
    }

    /// Mark a skin as the one being worn.
    pub fn select(&mut self, id: &str) -> Result<()> {
        self.skin_mut(id)?;
        self.index.selected = Some(id.to_string());
        self.save()
    }

    /// Move the PNG into `trash/skins/` and drop the entry. Deleting the selected skin
    /// clears the selection.
    pub fn delete(&mut self, id: &str) -> Result<()> {
        let i = self
            .index
            .skins
            .iter()
            .position(|s| s.id == id)
            .ok_or_else(|| Error::Invalid(t!("skins.error.missing", id = id)))?;
        let png = self.png_path(id);
        if png.exists() {
            move_to_trash(&self.paths, &png, "skins")?;
        }
        self.index.skins.remove(i);
        if self.index.selected.as_deref() == Some(id) {
            self.index.selected = None;
        }
        self.save()
    }

    fn skin_mut(&mut self, id: &str) -> Result<&mut Skin> {
        self.index
            .skins
            .iter_mut()
            .find(|s| s.id == id)
            .ok_or_else(|| Error::Invalid(t!("skins.error.missing", id = id)))
    }

    fn fresh_id(&self, name: &str) -> String {
        let base = slug(name, "skin");
        let taken = |id: &str| self.get(id).is_some() || self.png_path(id).exists();
        if !taken(&base) {
            return base;
        }
        (2..)
            .map(|n| format!("{base}-{n}"))
            .find(|id| !taken(id))
            .unwrap_or(base)
    }
}

fn clean_name(name: &str) -> Result<String> {
    let name: String = name.trim().chars().take(NAME_MAX_CHARS).collect();
    let name = name.trim().to_string();
    if name.is_empty() {
        Err(Error::Invalid(t!("skins.error.no_name").into()))
    } else {
        Ok(name)
    }
}

/// Width and height from a PNG, or an error if it is not a decodable PNG.
pub(crate) fn png_size(bytes: &[u8]) -> Option<(u32, u32)> {
    let reader = png::Decoder::new(std::io::Cursor::new(bytes)).read_info().ok()?;
    let info = reader.info();
    Some((info.width, info.height))
}

fn validate_skin_png(bytes: &[u8]) -> Result<()> {
    let (w, h) = png_size(bytes).ok_or_else(|| Error::Invalid(t!("skins.error.not_png").into()))?;
    if (w, h) != (64, 64) && (w, h) != (64, 32) {
        return Err(Error::Invalid(t!("skins.error.size", width = w.to_string(), height = h.to_string())));
    }
    // Header looks right; make sure the pixel data decodes too (a skin is tiny).
    let mut reader = png::Decoder::new(std::io::Cursor::new(bytes))
        .read_info()
        .map_err(|_| Error::Invalid(t!("skins.error.damaged").into()))?;
    let mut buf = vec![0; reader.output_buffer_size().unwrap_or(0)];
    reader
        .next_frame(&mut buf)
        .map_err(|_| Error::Invalid(t!("skins.error.damaged").into()))?;
    Ok(())
}
