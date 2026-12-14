use std::path::{Path, PathBuf};

/// The launcher data root: `JELLO_HOME`, else `<data_dir>/Jello`.
pub fn default_root() -> PathBuf {
    if let Some(p) = std::env::var_os("JELLO_HOME") {
        return PathBuf::from(p);
    }
    dirs::data_dir().unwrap_or_else(|| PathBuf::from(".")).join("Jello")
}

/// Layout under `<root>/game/`.
#[derive(Debug, Clone)]
pub struct GamePaths {
    pub root: PathBuf,
}

impl GamePaths {
    pub fn new(root: impl Into<PathBuf>) -> Self {
        Self { root: root.into() }
    }
    pub fn game(&self) -> PathBuf {
        self.root.join("game")
    }
    pub fn versions(&self) -> PathBuf {
        self.game().join("versions")
    }
    pub fn version_dir(&self, id: &str) -> PathBuf {
        self.versions().join(id)
    }
    pub fn version_json(&self, id: &str) -> PathBuf {
        self.version_dir(id).join(format!("{id}.json"))
    }
    pub fn version_jar(&self, id: &str) -> PathBuf {
        self.version_dir(id).join(format!("{id}.jar"))
    }
    pub fn libraries(&self) -> PathBuf {
        self.game().join("libraries")
    }
    pub fn assets(&self) -> PathBuf {
        self.game().join("assets")
    }
    pub fn asset_index(&self, id: &str) -> PathBuf {
        self.assets().join("indexes").join(format!("{id}.json"))
    }
    pub fn asset_object(&self, hash: &str) -> PathBuf {
        self.assets().join("objects").join(&hash[..2]).join(hash)
    }
    pub fn runtime_dir(&self, component: &str) -> PathBuf {
        self.game().join("runtimes").join(component)
    }
    pub fn natives(&self, version_id: &str) -> PathBuf {
        self.version_dir(version_id).join("natives")
    }
    pub fn cache(&self, name: &str) -> PathBuf {
        self.game().join("cache").join(name)
    }
}

pub(crate) fn part_path(dest: &Path) -> PathBuf {
    let mut s = dest.as_os_str().to_owned();
    s.push(".part");
    PathBuf::from(s)
}

/// `group:artifact:version[:classifier]` -> `group/path/artifact/version/artifact-version[-classifier].jar`
pub fn maven_path(name: &str) -> Option<String> {
    let (coords, ext) = match name.split_once('@') {
        Some((c, e)) => (c, e),
        None => (name, "jar"),
    };
    let mut it = coords.split(':');
    let group = it.next()?;
    let artifact = it.next()?;
    let version = it.next()?;
    let classifier = it.next();
    let file = match classifier {
        Some(c) => format!("{artifact}-{version}-{c}.{ext}"),
        None => format!("{artifact}-{version}.{ext}"),
    };
    Some(format!("{}/{artifact}/{version}/{file}", group.replace('.', "/")))
}
