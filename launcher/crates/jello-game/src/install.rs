//! Resolve versions (Mojang + Fabric), download what's missing, install the Jello jar.
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::sync::atomic::{AtomicU64, Ordering};
use std::time::Duration;

use serde::de::DeserializeOwned;

use crate::download::{DownloadItem, Downloader, Sink, is_present, sha1_bytes, sha1_file};
use crate::error::{Error, Result};
use crate::model::*;
use crate::paths::{GamePaths, maven_path};
use crate::rules::{Features, OsInfo, allowed};
use crate::{Progress, Step};

#[derive(Debug, Clone)]
pub struct Endpoints {
    pub version_manifest: String,
    pub runtime_index: String,
    pub assets_base: String,
    pub libraries_base: String,
    pub fabric_meta: String,
    /// Fabric Maven (loader libraries, Fabric API).
    pub fabric_maven: String,
}

impl Default for Endpoints {
    fn default() -> Self {
        Self {
            version_manifest: "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json".into(),
            runtime_index: "https://launchermeta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json".into(),
            assets_base: "https://resources.download.minecraft.net/".into(),
            libraries_base: "https://libraries.minecraft.net/".into(),
            fabric_meta: "https://meta.fabricmc.net".into(),
            fabric_maven: "https://maven.fabricmc.net/".into(),
        }
    }
}

#[derive(Debug, Clone)]
pub enum JavaChoice {
    /// Mojang's runtime for the component the version asks for, downloaded under `game/runtimes`.
    Managed,
    /// A Java the user already has: a `java(.exe)` or a Java home directory.
    Custom(PathBuf),
}

/// Fabric API, which Jello depends on, is installed into the profile's `mods/`.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum FabricApi {
    /// Newest build for the Minecraft version.
    Latest,
    /// An exact build, e.g. `0.169.0+26.3`.
    Version(String),
    /// Don't install it.
    Skip,
}

#[derive(Debug, Clone)]
pub struct InstallSpec {
    /// Launcher data root (`JELLO_HOME`). Game files live under `<root>/game`.
    pub root: PathBuf,
    pub mc_version: String,
    /// `None` = newest stable Fabric loader for `mc_version`.
    pub fabric_loader: Option<String>,
    pub java: JavaChoice,
    /// The profile's game folder (`profiles/<id>`): working dir, `mods/`, `crash-reports/`.
    pub profile_dir: PathBuf,
    /// The folder Fabric Loader loads mods from (passed as `-Dfabric.modsFolder`). `None` = `<profile_dir>/mods`.
    /// Jello's jar and Fabric API are installed here.
    pub mods_dir: Option<PathBuf>,
    /// Jello mod jar to copy to `<mods_dir>/jello.jar` (dev: `build/libs/sigma-0.1.0.jar`).
    pub jello_jar: Option<PathBuf>,
    pub fabric_api: FabricApi,
    pub endpoints: Endpoints,
    pub os: OsInfo,
    /// Simultaneous downloads.
    pub concurrency: usize,
    /// Re-hash files already on disk (default: size check only).
    pub verify_existing: bool,
}

impl InstallSpec {
    /// Where Fabric loads mods from.
    pub fn mods_folder(&self) -> PathBuf {
        self.mods_dir.clone().unwrap_or_else(|| self.profile_dir.join("mods"))
    }

    pub fn new(root: impl Into<PathBuf>, mc_version: impl Into<String>, profile_dir: impl Into<PathBuf>) -> Self {
        Self {
            root: root.into(),
            mc_version: mc_version.into(),
            fabric_loader: None,
            java: JavaChoice::Managed,
            profile_dir: profile_dir.into(),
            mods_dir: None,
            jello_jar: None,
            fabric_api: FabricApi::Latest,
            endpoints: Endpoints::default(),
            os: OsInfo::detect(),
            concurrency: 16,
            verify_existing: false,
        }
    }
}

/// Everything `launch` needs, resolved from the (now local) metadata.
#[derive(Debug, Clone)]
pub struct Prepared {
    pub paths: GamePaths,
    pub os: OsInfo,
    pub mc_version: String,
    /// The Fabric profile id (`fabric-loader-0.20.1-26.3`).
    pub version_id: String,
    /// Fabric profile merged over the vanilla version.
    pub version: VersionJson,
    pub java_exe: PathBuf,
    pub java_major: Option<u32>,
    pub profile_dir: PathBuf,
    /// Passed to the game as `-Dfabric.modsFolder`.
    pub mods_dir: PathBuf,
    pub classpath: Vec<PathBuf>,
    pub asset_index_id: String,
}

pub struct Installer;

impl Installer {
    /// Download and verify everything missing, then return what `launch` needs.
    /// Steps are reported in order: CheckingFiles, Java, GameFiles, Starting. For `Java` and
    /// `GameFiles`, `done`/`total` are bytes; for `CheckingFiles` they are files; `Starting` is 0/1.
    pub async fn prepare(spec: &InstallSpec, progress: impl Fn(Progress) + Send + Sync + 'static) -> Result<Prepared> {
        let sink = Sink::new(Arc::new(progress));
        sink.emit(Step::CheckingFiles, 0, 0, true);
        let paths = GamePaths::new(&spec.root);
        let client = reqwest::Client::builder()
            .user_agent(concat!("JelloLauncher/", env!("CARGO_PKG_VERSION")))
            .connect_timeout(Duration::from_secs(15))
            .read_timeout(Duration::from_secs(30))
            .build()?;
        let dl = Downloader::new(client, spec.concurrency);

        let meta = resolve_metadata(spec, &paths, &dl).await?;
        let version = merge(&meta.vanilla, &meta.fabric);
        let asset_ref = version
            .asset_index
            .clone()
            .ok_or_else(|| Error::NotFound("assetIndex in version json".into()))?;
        let index_bytes = fetch_verified(&dl, &asset_ref.url, &paths.asset_index(&asset_ref.id), Some(&asset_ref.sha1)).await?;
        let index: AssetIndex = serde_json::from_slice(&index_bytes)?;

        // What the game needs.
        let mut game_items = game_items(spec, &paths, &version, &meta.vanilla.id, &index)?;
        // the one Fabric API jar this folder keeps
        let mut fabric_api_keep = None;
        if let Some(item) = fabric_api_item(spec, &paths, &dl).await? {
            fabric_api_keep = item.dest.file_name().map(|n| n.to_string_lossy().into_owned());
            game_items.push(item);
        }
        fill_missing_meta(&dl, &mut game_items).await;

        // Java.
        let mut java = plan_java(spec, &paths, &version, &dl).await?;
        let java_items = std::mem::take(&mut java.items);

        // CheckingFiles: scan what's on disk.
        let total_files = (game_items.len() + java_items.len()) as u64;
        let verify = spec.verify_existing;
        let scan_sink = sink.clone();
        let (game_missing, java_missing) = tokio::task::spawn_blocking(move || {
            let done = AtomicU64::new(0);
            let check = |items: Vec<DownloadItem>| -> Vec<DownloadItem> {
                items
                    .into_iter()
                    .filter(|i| {
                        let missing = !is_present(i, verify);
                        let d = done.fetch_add(1, Ordering::Relaxed) + 1;
                        scan_sink.emit(Step::CheckingFiles, d, total_files, false);
                        missing
                    })
                    .collect()
            };
            let g = check(game_items);
            let j = check(java_items);
            (g, j)
        })
        .await
        .map_err(|e| Error::Other(e.to_string()))?;
        sink.emit(Step::CheckingFiles, total_files, total_files, true);

        // Java.
        let java_total: u64 = java_missing.iter().filter_map(|i| i.size).sum();
        sink.emit(Step::Java, 0, java_total, true);
        let counter = Arc::new(AtomicU64::new(0));
        if !java_missing.is_empty() {
            let (s, c) = (sink.clone(), counter.clone());
            dl.download_all(java_missing, counter.clone(), move |_| {
                s.emit(Step::Java, c.load(Ordering::Relaxed), java_total, false)
            })
            .await?;
        }
        java.finish(&paths)?;
        sink.emit(Step::Java, java_total, java_total, true);

        // Game files.
        let game_total: u64 = game_missing.iter().filter_map(|i| i.size).sum();
        sink.emit(Step::GameFiles, 0, game_total, true);
        let counter = Arc::new(AtomicU64::new(0));
        if !game_missing.is_empty() {
            let (s, c) = (sink.clone(), counter.clone());
            dl.download_all(game_missing, counter.clone(), move |_| {
                s.emit(Step::GameFiles, c.load(Ordering::Relaxed), game_total, false)
            })
            .await?;
        }
        sink.emit(Step::GameFiles, game_total, game_total, true);

        if let Some(keep) = &fabric_api_keep {
            remove_stale_fabric_api(&spec.mods_folder(), keep);
        }
        install_jello(spec).await?;

        let prepared = assemble(spec, &paths, &meta.vanilla, &meta.fabric, java.exe)?;
        sink.emit(Step::Starting, 0, 1, true);
        Ok(prepared)
    }
}

impl Prepared {
    /// Rebuild from files already on disk, no network (for launching straight away).
    pub fn load(spec: &InstallSpec) -> Result<Prepared> {
        let paths = GamePaths::new(&spec.root);
        let vanilla: VersionJson = read_json(&paths.version_json(&spec.mc_version))?;
        let fabric_id = find_fabric_id(&paths, spec)?;
        let fabric: VersionJson = read_json(&paths.version_json(&fabric_id))?;
        let version = merge(&vanilla, &fabric);
        let exe = match &spec.java {
            JavaChoice::Custom(p) => custom_java(p)?,
            JavaChoice::Managed => {
                let c = version.java_version.as_ref().map(|j| j.component.as_str()).unwrap_or("jre-legacy");
                paths.runtime_dir(c).join(spec.os.java_exe_rel())
            }
        };
        if !exe.exists() {
            return Err(Error::Java(format!("{} does not exist", exe.display())));
        }
        assemble(spec, &paths, &vanilla, &fabric, exe)
    }
}

fn find_fabric_id(paths: &GamePaths, spec: &InstallSpec) -> Result<String> {
    if let Some(l) = &spec.fabric_loader {
        return Ok(format!("fabric-loader-{l}-{}", spec.mc_version));
    }
    let suffix = format!("-{}", spec.mc_version);
    let mut best: Option<String> = None;
    for e in std::fs::read_dir(paths.versions())?.flatten() {
        let n = e.file_name().to_string_lossy().to_string();
        if n.starts_with("fabric-loader-") && n.ends_with(&suffix) && paths.version_json(&n).exists()
            && best.as_ref().is_none_or(|b| &n > b) {
                best = Some(n);
            }
    }
    best.ok_or_else(|| Error::NotFound("installed Fabric profile".into()))
}

fn assemble(spec: &InstallSpec, paths: &GamePaths, vanilla: &VersionJson, fabric: &VersionJson, java_exe: PathBuf) -> Result<Prepared> {
    let version = merge(vanilla, fabric);
    let mut classpath: Vec<PathBuf> = Vec::new();
    let mut keys = std::collections::HashSet::new();
    for lib in applicable_libs(&version, &spec.os) {
        let (_, dest) = lib_target(spec, paths, lib);
        classpath.push(dest);
        keys.insert(lib_key(&lib.name));
    }
    // the Jello client's own libraries that are in place; the game's own version of a library always wins
    for name in read_library_record(&spec.mods_folder()) {
        let Some(rel) = library_path(&name) else { continue };
        let p = paths.libraries().join(rel);
        if !keys.contains(&lib_key(&name)) && p.is_file() && !classpath.contains(&p) {
            classpath.push(p);
        }
    }
    classpath.push(paths.version_jar(&vanilla.id));
    let asset_index_id = version
        .asset_index
        .as_ref()
        .map(|a| a.id.clone())
        .or(version.assets.clone())
        .unwrap_or_default();
    Ok(Prepared {
        paths: paths.clone(),
        os: spec.os.clone(),
        mc_version: vanilla.id.clone(),
        version_id: fabric.id.clone(),
        java_major: version.java_version.as_ref().map(|j| j.major_version),
        version,
        java_exe,
        profile_dir: spec.profile_dir.clone(),
        mods_dir: spec.mods_folder(),
        classpath,
        asset_index_id,
    })
}

/// Fabric profile over vanilla: child libraries first, arguments appended, child main class.
pub(crate) fn merge(parent: &VersionJson, child: &VersionJson) -> VersionJson {
    let mut libs: Vec<Library> = Vec::new();
    let mut seen = std::collections::HashSet::new();
    for l in child.libraries.iter().chain(parent.libraries.iter()) {
        if seen.insert(lib_key(&l.name)) {
            libs.push(l.clone());
        }
    }
    let cat = |a: &[Argument], b: &[Argument]| [a, b].concat();
    VersionJson {
        id: child.id.clone(),
        inherits_from: None,
        main_class: child.main_class.clone(),
        arguments: Arguments {
            game: cat(&parent.arguments.game, &child.arguments.game),
            jvm: cat(&parent.arguments.jvm, &child.arguments.jvm),
            default_user_jvm: cat(&parent.arguments.default_user_jvm, &child.arguments.default_user_jvm),
        },
        asset_index: child.asset_index.clone().or(parent.asset_index.clone()),
        assets: child.assets.clone().or(parent.assets.clone()),
        downloads: if child.downloads.client.is_some() { child.downloads.clone() } else { parent.downloads.clone() },
        java_version: child.java_version.clone().or(parent.java_version.clone()),
        libraries: libs,
        kind: child.kind.clone().or(parent.kind.clone()),
    }
}

/// `group:artifact[:classifier]` without the version, so a child overrides a parent's version.
fn lib_key(name: &str) -> String {
    let mut it = name.split(':');
    let (g, a, _v, c) = (it.next(), it.next(), it.next(), it.next());
    format!("{}:{}:{}", g.unwrap_or(""), a.unwrap_or(""), c.unwrap_or(""))
}

fn applicable_libs<'a>(v: &'a VersionJson, os: &'a OsInfo) -> impl Iterator<Item = &'a Library> {
    let features = Features::default();
    v.libraries.iter().filter(move |l| allowed(&l.rules, os, &features))
}

fn lib_target(spec: &InstallSpec, paths: &GamePaths, lib: &Library) -> (DownloadItem, PathBuf) {
    let artifact = lib.downloads.as_ref().and_then(|d| d.artifact.as_ref());
    let item = if let Some(a) = artifact {
        let rel = a.path.clone().or_else(|| maven_path(&lib.name)).unwrap_or_default();
        DownloadItem {
            url: a.url.clone(),
            dest: paths.libraries().join(&rel),
            sha1: Some(a.sha1.clone()),
            size: Some(a.size),
            executable: false,
        }
    } else {
        let rel = maven_path(&lib.name).unwrap_or_default();
        let base = lib.url.clone().unwrap_or_else(|| spec.endpoints.libraries_base.clone());
        let base = if base.ends_with('/') { base } else { format!("{base}/") };
        DownloadItem {
            url: format!("{base}{rel}"),
            dest: paths.libraries().join(&rel),
            sha1: lib.sha1.clone(),
            size: lib.size,
            executable: false,
        }
    };
    let dest = item.dest.clone();
    (item, dest)
}

fn game_items(spec: &InstallSpec, paths: &GamePaths, v: &VersionJson, mc_id: &str, index: &AssetIndex) -> Result<Vec<DownloadItem>> {
    let mut items = Vec::new();
    let client = v.downloads.client.as_ref().ok_or_else(|| Error::NotFound("client download".into()))?;
    items.push(DownloadItem {
        url: client.url.clone(),
        dest: paths.version_jar(mc_id),
        sha1: Some(client.sha1.clone()),
        size: Some(client.size),
        executable: false,
    });
    for lib in applicable_libs(v, &spec.os) {
        items.push(lib_target(spec, paths, lib).0);
    }
    let base = &spec.endpoints.assets_base;
    let base = if base.ends_with('/') { base.clone() } else { format!("{base}/") };
    let mut objs: Vec<&AssetObject> = index.objects.values().collect();
    objs.sort_by(|a, b| a.hash.cmp(&b.hash));
    objs.dedup_by(|a, b| a.hash == b.hash);
    for o in objs {
        items.push(DownloadItem {
            url: format!("{base}{}/{}", &o.hash[..2], o.hash),
            dest: paths.asset_object(&o.hash),
            sha1: Some(o.hash.clone()),
            size: Some(o.size),
            executable: false,
        });
    }
    Ok(items)
}

/// Maven libraries without a published hash or size (Fabric loader): read `<jar>.sha1` and the
/// Content-Length for the ones we must download.
async fn fill_missing_meta(dl: &Downloader, items: &mut [DownloadItem]) {
    for item in items.iter_mut().filter(|i| (i.sha1.is_none() || i.size.is_none()) && !i.dest.exists()) {
        if item.size.is_none() {
            item.size = dl.head_len(&item.url).await;
        }
        if item.sha1.is_some() {
            continue;
        }
        if let Ok(b) = dl.get_bytes(&format!("{}.sha1", item.url)).await {
            let t = String::from_utf8_lossy(&b);
            let h = t.split_whitespace().next().unwrap_or("");
            if h.len() == 40 && h.chars().all(|c| c.is_ascii_hexdigit()) {
                item.sha1 = Some(h.to_ascii_lowercase());
            }
        }
    }
}

struct Metadata {
    vanilla: VersionJson,
    fabric: VersionJson,
}

async fn resolve_metadata(spec: &InstallSpec, paths: &GamePaths, dl: &Downloader) -> Result<Metadata> {
    // Mojang version JSON: the manifest gives its url and sha1.
    let manifest: VersionManifest = fetch_json_cached(dl, &spec.endpoints.version_manifest, &paths.cache("version_manifest.json")).await?;
    let entry = manifest
        .versions
        .iter()
        .find(|v| v.id == spec.mc_version)
        .ok_or_else(|| Error::NotFound(format!("Minecraft version {}", spec.mc_version)))?;
    let vbytes = fetch_verified(dl, &entry.url, &paths.version_json(&spec.mc_version), entry.sha1.as_deref()).await?;
    let vanilla: VersionJson = serde_json::from_slice(&vbytes)?;

    // Fabric loader + profile.
    let fm = spec.endpoints.fabric_meta.trim_end_matches('/');
    let loader = match &spec.fabric_loader {
        Some(l) => l.clone(),
        None => {
            let list: Vec<FabricLoaderEntry> =
                fetch_json_cached(dl, &format!("{fm}/v2/versions/loader/{}", spec.mc_version), &paths.cache(&format!("fabric_loaders_{}.json", spec.mc_version))).await?;
            list.iter()
                .find(|e| e.loader.stable)
                .or(list.first())
                .map(|e| e.loader.version.clone())
                .ok_or_else(|| Error::NotFound(format!("Fabric loader for {}", spec.mc_version)))?
        }
    };
    let fabric_id = format!("fabric-loader-{loader}-{}", spec.mc_version);
    let fpath = paths.version_json(&fabric_id);
    // A given loader+game version profile never changes: reuse it if present.
    let fbytes = if fpath.exists() {
        tokio::fs::read(&fpath).await?
    } else {
        let b = dl
            .get_bytes(&format!("{fm}/v2/versions/loader/{}/{loader}/profile/json", spec.mc_version))
            .await?;
        write_atomic(&fpath, &b).await?;
        b
    };
    let fabric: VersionJson = serde_json::from_slice(&fbytes)?;
    Ok(Metadata { vanilla, fabric })
}

async fn write_atomic(path: &Path, data: &[u8]) -> Result<()> {
    if let Some(p) = path.parent() {
        tokio::fs::create_dir_all(p).await?;
    }
    let tmp = crate::paths::part_path(path);
    tokio::fs::write(&tmp, data).await?;
    if path.exists() {
        let _ = tokio::fs::remove_file(path).await;
    }
    tokio::fs::rename(&tmp, path).await?;
    Ok(())
}

/// Use `path` if it matches `sha1`; else download it (falling back to a stale copy when offline).
async fn fetch_verified(dl: &Downloader, url: &str, path: &Path, sha1: Option<&str>) -> Result<Vec<u8>> {
    if let (Some(want), Ok(existing)) = (sha1, tokio::fs::read(path).await)
        && sha1_bytes(&existing).eq_ignore_ascii_case(want) {
            return Ok(existing);
        }
    match dl.get_bytes(url).await {
        Ok(b) => {
            if let Some(want) = sha1 {
                let got = sha1_bytes(&b);
                if !got.eq_ignore_ascii_case(want) {
                    return Err(Error::Sha1Mismatch { path: path.to_path_buf(), expected: want.into(), actual: got });
                }
            }
            write_atomic(path, &b).await?;
            Ok(b)
        }
        Err(e) => match tokio::fs::read(path).await {
            Ok(old) if sha1.is_none() => Ok(old),
            _ => Err(e),
        },
    }
}

/// Always asks the network; on failure uses the last good copy.
async fn fetch_json_cached<T: DeserializeOwned>(dl: &Downloader, url: &str, cache: &Path) -> Result<T> {
    let fetched = if cache.exists() { dl.get_bytes_quick(url).await } else { dl.get_bytes(url).await };
    match fetched {
        Ok(b) => {
            let v: T = serde_json::from_slice(&b)?;
            write_atomic(cache, &b).await?;
            Ok(v)
        }
        Err(e) => match std::fs::read(cache) {
            Ok(old) => Ok(serde_json::from_slice(&old)?),
            Err(_) => Err(e),
        },
    }
}

fn read_json<T: DeserializeOwned>(p: &Path) -> Result<T> {
    let b = std::fs::read(p).map_err(|e| Error::Other(format!("{}: {e}", p.display())))?;
    Ok(serde_json::from_slice(&b)?)
}

// ---------------------------------------------------------------- Java

struct JavaPlan {
    items: Vec<DownloadItem>,
    exe: PathBuf,
    /// Marker to write once everything is downloaded: (path, content).
    marker: Option<(PathBuf, String)>,
    #[cfg_attr(not(unix), allow(dead_code))]
    links: Vec<(PathBuf, String)>,
}

impl JavaPlan {
    fn finish(&self, _paths: &GamePaths) -> Result<()> {
        #[cfg(unix)]
        for (link, target) in &self.links {
            if link.symlink_metadata().is_err() {
                std::os::unix::fs::symlink(target, link)?;
            }
        }
        if !self.exe.exists() {
            return Err(Error::Java(format!("{} missing after install", self.exe.display())));
        }
        if let Some((p, c)) = &self.marker {
            std::fs::write(p, c)?;
        }
        Ok(())
    }
}

fn custom_java(p: &Path) -> Result<PathBuf> {
    let exe = if p.is_dir() {
        // a Java home (bin/java.exe, bin/java) or a Mac JDK bundle (Foo.jdk/Contents/Home/bin/java)
        let candidates = [p.join("bin").join("java.exe"), p.join("bin").join("java"), p.join("Contents").join("Home").join("bin").join("java")];
        candidates.iter().find(|c| c.exists()).cloned().unwrap_or_else(|| p.join("bin").join("java"))
    } else {
        p.to_path_buf()
    };
    if !exe.exists() {
        return Err(Error::Java(format!("{} does not exist", exe.display())));
    }
    Ok(exe)
}

async fn plan_java(spec: &InstallSpec, paths: &GamePaths, v: &VersionJson, dl: &Downloader) -> Result<JavaPlan> {
    if let JavaChoice::Custom(p) = &spec.java {
        return Ok(JavaPlan { items: vec![], exe: custom_java(p)?, marker: None, links: vec![] });
    }
    let component = v.java_version.as_ref().map(|j| j.component.clone()).unwrap_or_else(|| "jre-legacy".into());
    let dir = paths.runtime_dir(&component);
    let exe = dir.join(spec.os.java_exe_rel());
    let marker_path = dir.join(".complete");

    let index: RuntimeIndex = fetch_json_cached(dl, &spec.endpoints.runtime_index, &paths.cache("java_runtime_index.json")).await?;
    let entry = index
        .get(spec.os.runtime_platform())
        .and_then(|p| p.get(&component))
        .and_then(|e| e.first())
        .ok_or_else(|| Error::Java(format!("no {component} runtime for {}", spec.os.runtime_platform())))?;
    let version_name = entry.version.name.clone();
    if exe.exists() && std::fs::read_to_string(&marker_path).is_ok_and(|s| s == version_name) {
        return Ok(JavaPlan { items: vec![], exe, marker: None, links: vec![] });
    }
    let mpath = paths.cache(&format!("java_{component}_{}.json", entry.manifest.sha1));
    let mbytes = fetch_verified(dl, &entry.manifest.url, &mpath, Some(&entry.manifest.sha1)).await?;
    let manifest: RuntimeManifest = serde_json::from_slice(&mbytes)?;
    let mut items = Vec::new();
    let mut links = Vec::new();
    let mut names: Vec<_> = manifest.files.iter().collect();
    names.sort_by(|a, b| a.0.cmp(b.0));
    for (rel, f) in names {
        match f.kind.as_str() {
            "directory" => std::fs::create_dir_all(dir.join(rel))?,
            "file" => {
                if let Some(d) = &f.downloads {
                    items.push(DownloadItem {
                        url: d.raw.url.clone(),
                        dest: dir.join(rel),
                        sha1: Some(d.raw.sha1.clone()),
                        size: Some(d.raw.size),
                        executable: f.executable,
                    });
                }
            }
            "link" => {
                if let Some(t) = &f.target {
                    links.push((dir.join(rel), t.clone()));
                }
            }
            _ => {}
        }
    }
    Ok(JavaPlan { items, exe, marker: Some((marker_path, version_name)), links })
}

// ---------------------------------------------------------------- Fabric API

fn fabric_api_file(version: &str) -> String {
    format!("fabric-api-{version}.jar")
}

async fn fabric_api_item(spec: &InstallSpec, paths: &GamePaths, dl: &Downloader) -> Result<Option<DownloadItem>> {
    let base = spec.endpoints.fabric_maven.trim_end_matches('/');
    let version = match &spec.fabric_api {
        FabricApi::Skip => return Ok(None),
        FabricApi::Version(v) => v.clone(),
        FabricApi::Latest => {
            let url = format!("{base}/net/fabricmc/fabric-api/fabric-api/maven-metadata.xml");
            let cache = paths.cache("fabric_api_metadata.xml");
            let fetched = if cache.exists() { dl.get_bytes_quick(&url).await } else { dl.get_bytes(&url).await };
            let xml = match fetched {
                Ok(b) => {
                    write_atomic(&cache, &b).await?;
                    String::from_utf8_lossy(&b).into_owned()
                }
                Err(e) => std::fs::read_to_string(&cache).map_err(|_| e)?,
            };
            newest_fabric_api(&xml, &spec.mc_version).ok_or_else(|| Error::NotFound(format!("Fabric API for {}", spec.mc_version)))?
        }
    };
    let url_version = version.replace('+', "%2B");
    Ok(Some(DownloadItem {
        url: format!("{base}/net/fabricmc/fabric-api/fabric-api/{url_version}/fabric-api-{url_version}.jar"),
        dest: spec.mods_folder().join(fabric_api_file(&version)),
        sha1: None,
        size: None,
        executable: false,
    }))
}

/// The newest Fabric API build for `mc_version` in Fabric Maven's `maven-metadata.xml`, compared as numbers
/// (0.169.10 is newer than 0.169.9), not by where it is in the list.
fn newest_fabric_api(xml: &str, mc_version: &str) -> Option<String> {
    let suffix = format!("+{mc_version}");
    xml.split("<version>")
        .skip(1)
        .filter_map(|c| c.split_once("</version>").map(|(v, _)| v.trim()))
        .filter(|v| v.ends_with(&suffix))
        .max_by(|a, b| numeric_cmp(a, b))
        .map(str::to_string)
}

/// `0.169.10+26.3` against `0.169.9+26.3`: dot by dot as numbers, the build part after `+` left out.
fn numeric_cmp(a: &str, b: &str) -> std::cmp::Ordering {
    let parts = |v: &str| -> Vec<u64> { v.split_once('+').map_or(v, |(c, _)| c).split('.').map(|p| p.parse().unwrap_or(0)).collect() };
    let (x, y) = (parts(a), parts(b));
    (0..x.len().max(y.len())).map(|i| x.get(i).unwrap_or(&0).cmp(y.get(i).unwrap_or(&0))).find(|o| o.is_ne()).unwrap_or(std::cmp::Ordering::Equal)
}

/// A different Fabric API jar left from an earlier build would clash with the new one: in `mods` (the folder of one
/// Minecraft version), every `fabric-api-*.jar` but `keep` goes.
fn remove_stale_fabric_api(mods: &Path, keep: &str) {
    if let Ok(rd) = std::fs::read_dir(mods) {
        for e in rd.flatten() {
            let n = e.file_name().to_string_lossy().into_owned();
            if n.starts_with("fabric-api-") && n.ends_with(".jar") && n != keep {
                let _ = std::fs::remove_file(e.path());
            }
        }
    }
}

// ---------------------------------------------------------------- Jello's libraries

/// In a mods folder: the Java libraries the Jello client there needs on the classpath (MinecraftAuth, for Microsoft
/// login), as Maven names. They are plain libraries, not mods, so they are kept with Mojang's and Fabric's under
/// `game/libraries`. The Jello launcher writes this when Play puts the client in place, and the game starts with
/// those of them that are there.
pub const LIBRARY_RECORD: &str = ".jello-libraries.json";

/// `group:artifact:version` -> its path under `game/libraries` (`group/path/artifact/version/artifact-version.jar`).
/// `None` for any other shape, or a part with something besides letters, digits, `.`, `_` and `-`, so the path
/// can't leave its own folder.
pub fn library_path(name: &str) -> Option<String> {
    let word = |s: &str| {
        !s.is_empty() && !s.starts_with('.') && !s.ends_with('.') && !s.contains("..") && s.bytes().all(|b| b.is_ascii_alphanumeric() || matches!(b, b'.' | b'_' | b'-'))
    };
    let [group, artifact, version] = name.split(':').collect::<Vec<_>>()[..] else { return None };
    (word(group) && word(artifact) && word(version)).then(|| maven_path(name)).flatten()
}

/// The library names recorded in `mods` (any that isn't a plain Maven name is left out).
pub fn read_library_record(mods: &Path) -> Vec<String> {
    std::fs::read(mods.join(LIBRARY_RECORD))
        .ok()
        .and_then(|b| serde_json::from_slice::<serde_json::Value>(&b).ok())
        .and_then(|v| v.get("libraries")?.as_array().map(|a| a.iter().filter_map(|s| s.as_str()).filter(|s| library_path(s).is_some()).map(String::from).collect()))
        .unwrap_or_default()
}

pub fn write_library_record(mods: &Path, names: &[String]) -> std::io::Result<()> {
    std::fs::create_dir_all(mods)?;
    std::fs::write(mods.join(LIBRARY_RECORD), serde_json::json!({ "libraries": names }).to_string())
}

// ---------------------------------------------------------------- Jello jar

async fn install_jello(spec: &InstallSpec) -> Result<()> {
    let Some(src) = &spec.jello_jar else { return Ok(()) };
    let mods = spec.mods_folder();
    tokio::fs::create_dir_all(&mods).await?;
    let dest = mods.join("jello.jar");
    let (s, d) = (src.clone(), dest.clone());
    let same = tokio::task::spawn_blocking(move || -> std::io::Result<bool> {
        if !d.exists() {
            return Ok(false);
        }
        if std::fs::metadata(&s)?.len() != std::fs::metadata(&d)?.len() {
            return Ok(false);
        }
        Ok(sha1_file(&s)? == sha1_file(&d)?)
    })
    .await
    .map_err(|e| Error::Other(e.to_string()))??;
    if !same {
        tokio::fs::copy(src, &dest).await.map_err(|e| Error::Other(format!("copying {}: {e}", src.display())))?;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::mock::{MockServer, build_world};
    use std::sync::Mutex;

    fn win() -> OsInfo {
        OsInfo { name: "windows".into(), arch: "x86_64".into(), version: Some("10.0.26300".into()) }
    }

    fn spec(root: &Path, srv: &MockServer) -> InstallSpec {
        let mut s = InstallSpec::new(root, "26.3", root.join("profiles/p1"));
        s.endpoints = srv.endpoints();
        s.os = win();
        s.concurrency = 4;
        s
    }

    async fn world() -> (MockServer, crate::mock::World) {
        let srv = MockServer::start().await;
        let jar: Vec<u8> = (0..120_000u32).map(|i| (i % 251) as u8).collect();
        let w = build_world(&srv, "26.3", jar, "net.fabricmc.loader.impl.launch.knot.KnotClient");
        (srv, w)
    }

    fn collect() -> (Arc<Mutex<Vec<Progress>>>, impl Fn(Progress) + Send + Sync + 'static) {
        let v = Arc::new(Mutex::new(Vec::new()));
        let v2 = v.clone();
        (v, move |p| v2.lock().unwrap().push(p))
    }

    #[test]
    fn real_26_3_json_parses_and_merges() {
        let v: VersionJson = serde_json::from_str(include_str!("../tests/fixtures/mojang-26.3.json")).unwrap();
        let f: VersionJson = serde_json::from_str(include_str!("../tests/fixtures/fabric-profile-0.20.1-26.3.json")).unwrap();
        assert_eq!(v.java_version.as_ref().unwrap().component, "java-runtime-epsilon");
        let m = merge(&v, &f);
        assert_eq!(m.id, "fabric-loader-0.20.1-26.3");
        assert_eq!(m.main_class, "net.fabricmc.loader.impl.launch.knot.KnotClient");
        assert_eq!(m.libraries[0].name, "org.ow2.asm:asm:9.10.1", "fabric libraries come first");
        let os = win();
        let libs: Vec<_> = applicable_libs(&m, &os).collect();
        assert!(libs.iter().any(|l| l.name.ends_with("lwjgl:3.4.3:natives-windows")));
        assert!(!libs.iter().any(|l| l.name.contains("natives-linux") || l.name.contains("natives-macos")));
        assert!(!libs.iter().any(|l| l.name.contains("java-objc-bridge")));
    }

    #[tokio::test]
    async fn prepare_installs_everything_then_is_a_no_op() {
        let (srv, w) = world().await;
        let dir = tempfile::tempdir().unwrap();
        let mut s = spec(dir.path(), &srv);
        let jello = dir.path().join("sigma-0.1.0.jar");
        std::fs::write(&jello, b"jello-jar").unwrap();
        s.jello_jar = Some(jello);

        let (events, cb) = collect();
        let p = Installer::prepare(&s, cb).await.unwrap();

        // Steps arrive in order and each ends complete.
        let ev = events.lock().unwrap().clone();
        let order: Vec<Step> = ev.iter().map(|e| e.step).fold(Vec::new(), |mut a, s| {
            if a.last() != Some(&s) {
                a.push(s)
            }
            a
        });
        assert_eq!(order, vec![Step::CheckingFiles, Step::Java, Step::GameFiles, Step::Starting]);
        let last = |step| ev.iter().rev().find(|e| e.step == step).copied().unwrap();
        assert_eq!(last(Step::GameFiles).done, w.total_game_bytes);
        assert_eq!(last(Step::GameFiles).total, w.total_game_bytes);
        assert_eq!(last(Step::Java).total, w.total_java_bytes);
        assert_eq!(last(Step::CheckingFiles).done, last(Step::CheckingFiles).total);

        assert_eq!(p.version_id, "fabric-loader-0.20.1-26.3");
        assert!(p.java_exe.ends_with("bin/java.exe") && p.java_exe.exists());
        assert!(p.classpath.iter().all(|c| c.exists()), "{:?}", p.classpath);
        assert!(p.classpath.last().unwrap().ends_with("26.3.jar"));
        assert_eq!(p.classpath.len(), w.library_count + 1);
        assert_eq!(std::fs::read(s.profile_dir.join("mods/jello.jar")).unwrap(), b"jello-jar");
        assert_eq!(std::fs::read(s.profile_dir.join("mods/fabric-api-0.3.0+26.3.jar")).unwrap(), b"fabric-api 0.3.0");
        // No linux native was fetched.
        assert_eq!(srv.hits("/libs/com/example/native/1.0/native-1.0-natives-linux.jar"), 0);

        // Second run: only metadata is requested, nothing is re-downloaded.
        srv.reset_hits();
        let (events2, cb2) = collect();
        Installer::prepare(&s, cb2).await.unwrap();
        for path in ["/client.jar", "/libs/com/example/liba/1.0/liba-1.0.jar", "/rt/manifest.json"] {
            assert_eq!(srv.hits(path), 0, "{path} fetched again");
        }
        assert!(srv.hits("/mc/version_manifest_v2.json") >= 1);
        let ev2 = events2.lock().unwrap().clone();
        assert_eq!(ev2.iter().rev().find(|e| e.step == Step::GameFiles).unwrap().total, 0);

        // And Prepared::load rebuilds the same thing with no network at all.
        let p2 = Prepared::load(&s).unwrap();
        assert_eq!(p2.classpath, p.classpath);
        assert_eq!(p2.java_exe, p.java_exe);
    }

    #[test]
    fn library_names_stay_in_their_folder() {
        assert_eq!(library_path("net.raphimc:MinecraftAuth:5.0.2").as_deref(), Some("net/raphimc/MinecraftAuth/5.0.2/MinecraftAuth-5.0.2.jar"));
        assert_eq!(library_path("net.lenni0451.commons:httpclient:1.9.2").as_deref(), Some("net/lenni0451/commons/httpclient/1.9.2/httpclient-1.9.2.jar"));
        for bad in ["", "a:b", "a:b:c:natives", "a:b:c@zip", "..:b:c", "a:..:c", "a:b:..", ".a:b:c", "a.:b:c", "a..b:c:d", "a::c", "a/b:c:d", "a:b\\c:d", "a:b:c d", "a:b:%2e%2e"] {
            assert_eq!(library_path(bad), None, "{bad}");
        }
    }

    #[tokio::test]
    async fn recorded_libraries_join_the_classpath() {
        let (srv, _) = world().await;
        let dir = tempfile::tempdir().unwrap();
        let s = spec(dir.path(), &srv);
        let before = Installer::prepare(&s, |_| {}).await.unwrap().classpath;
        let libs = GamePaths::new(dir.path()).libraries();
        let mods = s.mods_folder();
        let auth = libs.join("net/raphimc/MinecraftAuth/5.0.2/MinecraftAuth-5.0.2.jar");
        let clash = libs.join("com/example/liba/9.9/liba-9.9.jar");
        for p in [&auth, &clash] {
            std::fs::create_dir_all(p.parent().unwrap()).unwrap();
            std::fs::write(p, b"jar").unwrap();
        }
        // one in place, one missing, one that would replace a library of the game's own, one that isn't a Maven name
        let names = ["net.raphimc:MinecraftAuth:5.0.2", "net.lenni0451.commons:gson:1.9.2", "com.example:liba:9.9", "..:x:1"].map(String::from);
        write_library_record(&mods, &names).unwrap();
        assert_eq!(read_library_record(&mods), names[..3]);

        let p = Installer::prepare(&s, |_| {}).await.unwrap();
        assert_eq!(p.classpath.len(), before.len() + 1, "{:?}", p.classpath);
        assert_eq!(p.classpath[p.classpath.len() - 2], auth);
        assert!(p.classpath.last().unwrap().ends_with("26.3.jar"));
        assert!(!p.classpath.contains(&clash));
        // a quick start reads the same record
        assert_eq!(Prepared::load(&s).unwrap().classpath, p.classpath);
        // without the record the game starts as before
        std::fs::remove_file(mods.join(LIBRARY_RECORD)).unwrap();
        assert_eq!(Prepared::load(&s).unwrap().classpath, before);
    }

    #[tokio::test]
    async fn offline_prepare_uses_cached_metadata() {
        let (srv, _) = world().await;
        let dir = tempfile::tempdir().unwrap();
        let mut s = spec(dir.path(), &srv);
        Installer::prepare(&s, |_| {}).await.unwrap();
        s.endpoints = Endpoints {
            version_manifest: "http://127.0.0.1:1/m.json".into(),
            runtime_index: "http://127.0.0.1:1/r.json".into(),
            assets_base: "http://127.0.0.1:1/a/".into(),
            libraries_base: "http://127.0.0.1:1/l/".into(),
            fabric_meta: "http://127.0.0.1:1/f".into(),
            fabric_maven: "http://127.0.0.1:1/m/".into(),
        };
        let p = Installer::prepare(&s, |_| {}).await.expect("offline relaunch should work from cache");
        assert!(p.java_exe.exists());
    }

    #[tokio::test]
    async fn resumes_truncated_downloads_and_retries_failures() {
        let (srv, _) = world().await;
        let dir = tempfile::tempdir().unwrap();
        let s = spec(dir.path(), &srv);
        srv.truncate_once("/client.jar"); // connection drops half way: must resume with Range
        srv.fail_once("/libs/com/example/liba/1.0/liba-1.0.jar"); // 500 then fine
        srv.corrupt_once("/libs/com/example/libb/2.0/libb-2.0.jar"); // bad sha1 then fine
        Installer::prepare(&s, |_| {}).await.unwrap();
        let ranged = srv.range_requests();
        assert!(ranged.iter().any(|(p, r)| p == "/client.jar" && r.starts_with("bytes=")), "{ranged:?}");
        assert!(srv.hits("/libs/com/example/liba/1.0/liba-1.0.jar") >= 2);
        assert!(srv.hits("/libs/com/example/libb/2.0/libb-2.0.jar") >= 2);
        let jar = std::fs::read(GamePaths::new(dir.path()).version_jar("26.3")).unwrap();
        assert_eq!(jar.len(), 120_000);
        assert_eq!(jar[1000], (1000 % 251) as u8);
    }

    #[tokio::test]
    async fn picks_up_an_existing_part_file_and_verify_existing_repairs_corruption() {
        let (srv, _) = world().await;
        let dir = tempfile::tempdir().unwrap();
        let mut s = spec(dir.path(), &srv);
        let paths = GamePaths::new(dir.path());

        // A leftover .part from an earlier run of the launcher.
        let jar_part = crate::paths::part_path(&paths.version_jar("26.3"));
        std::fs::create_dir_all(jar_part.parent().unwrap()).unwrap();
        let full: Vec<u8> = (0..120_000u32).map(|i| (i % 251) as u8).collect();
        std::fs::write(&jar_part, &full[..50_000]).unwrap();
        Installer::prepare(&s, |_| {}).await.unwrap();
        assert!(srv.range_requests().iter().any(|(p, r)| p == "/client.jar" && r == "bytes=50000-"));
        assert_eq!(std::fs::read(paths.version_jar("26.3")).unwrap(), full);

        // Same-size corruption is invisible to the size check but caught with verify_existing.
        let lib = paths.libraries().join("com/example/liba/1.0/liba-1.0.jar");
        std::fs::write(&lib, vec![0u8; 70_000]).unwrap();
        srv.reset_hits();
        Installer::prepare(&s, |_| {}).await.unwrap();
        assert_eq!(srv.hits("/libs/com/example/liba/1.0/liba-1.0.jar"), 0);
        s.verify_existing = true;
        Installer::prepare(&s, |_| {}).await.unwrap();
        assert_eq!(srv.hits("/libs/com/example/liba/1.0/liba-1.0.jar"), 1);
        assert_eq!(std::fs::read(&lib).unwrap(), vec![1u8; 70_000]);
        assert_eq!(srv.hits("/client.jar"), 0, "only the damaged file is refetched");
    }

    #[tokio::test]
    async fn fabric_api_versions_and_stale_cleanup() {
        let (srv, _) = world().await;
        let dir = tempfile::tempdir().unwrap();
        let mut s = spec(dir.path(), &srv);
        let mods = s.profile_dir.join("mods");
        s.fabric_api = FabricApi::Version("0.2.0+26.3".into());
        Installer::prepare(&s, |_| {}).await.unwrap();
        assert!(mods.join("fabric-api-0.2.0+26.3.jar").exists());
        assert_eq!(srv.hits("/fabricmaven/net/fabricmc/fabric-api/fabric-api/maven-metadata.xml"), 0);
        s.fabric_api = FabricApi::Latest; // newer build replaces the old jar, but other mods stay
        std::fs::write(mods.join("other.jar"), b"x").unwrap();
        Installer::prepare(&s, |_| {}).await.unwrap();
        assert!(mods.join("fabric-api-0.3.0+26.3.jar").exists());
        assert!(!mods.join("fabric-api-0.2.0+26.3.jar").exists());
        assert!(mods.join("other.jar").exists());
        s.fabric_api = FabricApi::Skip;
        s.profile_dir = dir.path().join("profiles/p2");
        Installer::prepare(&s, |_| {}).await.unwrap();
        assert!(!s.profile_dir.join("mods").exists() || std::fs::read_dir(s.profile_dir.join("mods")).unwrap().count() == 0);
    }

    #[test]
    fn the_newest_fabric_api_is_found_by_number_and_only_it_stays() {
        let xml = "<versions><version>0.169.9+26.3</version><version>0.169.10+26.3</version><version>0.169.2+26.3</version><version>0.169.11+26.4.1</version><version>0.170.0+26.3-pre1</version></versions>";
        assert_eq!(newest_fabric_api(xml, "26.3").as_deref(), Some("0.169.10+26.3"));
        assert_eq!(newest_fabric_api(xml, "26.4.1").as_deref(), Some("0.169.11+26.4.1"));
        assert_eq!(newest_fabric_api(xml, "26.5"), None);
        let d = tempfile::tempdir().unwrap();
        for n in ["fabric-api-0.169.9+26.3.jar", "fabric-api-0.169.10+26.3.jar", "fabric-api-notes.txt", "other.jar"] {
            std::fs::write(d.path().join(n), b"x").unwrap();
        }
        // a string sort would have kept 0.169.9 and thrown away the one just fetched
        remove_stale_fabric_api(d.path(), "fabric-api-0.169.10+26.3.jar");
        let mut left: Vec<String> = std::fs::read_dir(d.path()).unwrap().flatten().map(|e| e.file_name().to_string_lossy().into_owned()).collect();
        left.sort();
        assert_eq!(left, ["fabric-api-0.169.10+26.3.jar", "fabric-api-notes.txt", "other.jar"]);
    }

    #[tokio::test]
    async fn custom_java_skips_the_runtime_download() {
        let (srv, _) = world().await;
        let dir = tempfile::tempdir().unwrap();
        let mut s = spec(dir.path(), &srv);
        let fake = dir.path().join("myjava/bin");
        std::fs::create_dir_all(&fake).unwrap();
        std::fs::write(fake.join("java.exe"), b"x").unwrap();
        s.java = JavaChoice::Custom(dir.path().join("myjava"));
        let p = Installer::prepare(&s, |_| {}).await.unwrap();
        assert!(p.java_exe.ends_with("myjava/bin/java.exe"));
        assert_eq!(srv.hits("/runtime/all.json"), 0);
        s.java = JavaChoice::Custom(dir.path().join("nope"));
        assert!(matches!(Installer::prepare(&s, |_| {}).await, Err(Error::Java(_))));
    }

    #[tokio::test]
    async fn unknown_version_is_a_clean_error() {
        let (srv, _) = world().await;
        let dir = tempfile::tempdir().unwrap();
        let mut s = spec(dir.path(), &srv);
        s.mc_version = "99.9".into();
        assert!(matches!(Installer::prepare(&s, |_| {}).await, Err(Error::NotFound(_))));
    }
}
