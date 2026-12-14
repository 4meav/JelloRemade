//! Crash report discovery and "likely cause" analysis.
use std::io::Read;
use std::path::{Path, PathBuf};
use std::time::SystemTime;

/// Package prefixes that are never blamed.
const IGNORED: &[&str] = &[
    "net.minecraft.",
    "com.mojang.",
    "net.fabricmc.",
    "org.spongepowered.",
    "java.",
    "javax.",
    "jdk.",
    "sun.",
    "com.sun.",
    "org.lwjgl.",
    "io.netty.",
    "it.unimi.",
    "com.google.",
    "org.apache.",
    "org.joml.",
    "org.objectweb.",
    "org.slf4j.",
    "com.llamalad7.",
];

/// Newest file in `crash-reports/` modified at or after `since`.
pub fn find_crash_report(game_dir: &Path, since: SystemTime) -> Option<PathBuf> {
    let dir = game_dir.join("crash-reports");
    let floor = since; // the game writes its report after we spawned it
    std::fs::read_dir(dir)
        .ok()?
        .filter_map(|e| e.ok())
        .filter(|e| e.path().extension().is_some_and(|x| x == "txt"))
        .filter_map(|e| Some((e.metadata().ok()?.modified().ok()?, e.path())))
        .filter(|(t, _)| *t >= floor)
        .max_by_key(|(t, _)| *t)
        .map(|(_, p)| p)
}

/// Class names from the first stack trace in `text` (crash report or captured stderr),
/// at most `limit` frames.
pub fn top_frames(text: &str, limit: usize) -> Vec<String> {
    let mut out = Vec::new();
    for line in text.lines() {
        if line.starts_with("A detailed walkthrough") {
            break;
        }
        let t = line.trim_start();
        if let Some(rest) = t.strip_prefix("at ")
            && let Some((method, _)) = rest.split_once('(') {
                // `module//pkg.Class.method` or `pkg.Class.method`
                let method = method.rsplit("//").next().unwrap_or(method);
                if let Some((class, _)) = method.rsplit_once('.') {
                    out.push(class.to_string());
                    if out.len() >= limit {
                        break;
                    }
                }
            }
    }
    out
}

fn package_of(class: &str) -> &str {
    class.rsplit_once('.').map(|(p, _)| p).unwrap_or("")
}

/// First frame outside Minecraft, Fabric and the JDK -> its package.
pub fn blame_package(frames: &[String]) -> Option<String> {
    frames
        .iter()
        .find(|c| !IGNORED.iter().any(|p| c.starts_with(p)) && !package_of(c).is_empty())
        .map(|c| package_of(c).to_string())
}

/// `(package prefix, mod id)` for every mod in `mods_dir`, including jars nested in them.
pub fn mod_packages(mods_dir: &Path) -> Vec<(String, String)> {
    let mut out = Vec::new();
    let Ok(rd) = std::fs::read_dir(mods_dir) else { return out };
    for e in rd.flatten() {
        let p = e.path();
        if p.extension().is_some_and(|x| x == "jar")
            && let Ok(f) = std::fs::File::open(&p) {
                scan_jar(f, 0, &mut out);
            }
    }
    out
}

fn scan_jar<R: Read + std::io::Seek>(r: R, depth: u32, out: &mut Vec<(String, String)>) {
    let Ok(mut zip) = zip::ZipArchive::new(r) else { return };
    if let Some(json) = read_entry(&mut zip, "fabric.mod.json").and_then(|b| serde_json::from_slice::<serde_json::Value>(&b).ok())
        && let Some(id) = json.get("id").and_then(|v| v.as_str()) {
            let id = id.to_string();
            if let Some(eps) = json.get("entrypoints").and_then(|v| v.as_object()) {
                for list in eps.values().filter_map(|v| v.as_array()) {
                    for ep in list {
                        let name = ep.as_str().or_else(|| ep.get("value").and_then(|v| v.as_str()));
                        if let Some(class) = name.map(|n| n.split("::").next().unwrap_or(n)) {
                            let pkg = package_of(class);
                            if !pkg.is_empty() {
                                out.push((pkg.to_string(), id.clone()));
                            }
                        }
                    }
                }
            }
            if let Some(mixins) = json.get("mixins").and_then(|v| v.as_array()) {
                for m in mixins {
                    let file = m.as_str().or_else(|| m.get("config").and_then(|v| v.as_str()));
                    if let Some(cfg) = file.and_then(|f| read_entry(&mut zip, f))
                        && let Some(pkg) = serde_json::from_slice::<serde_json::Value>(&cfg)
                            .ok()
                            .and_then(|v| v.get("package").and_then(|p| p.as_str()).map(String::from))
                        {
                            out.push((pkg, id.clone()));
                        }
                }
            }
        }
    if depth < 2 {
        let nested: Vec<String> = (0..zip.len())
            .filter_map(|i| zip.name_for_index(i).map(String::from))
            .filter(|n| n.starts_with("META-INF/jars/") && n.ends_with(".jar"))
            .collect();
        for n in nested {
            if let Some(bytes) = read_entry(&mut zip, &n) {
                scan_jar(std::io::Cursor::new(bytes), depth + 1, out);
            }
        }
    }
}

fn read_entry<R: Read + std::io::Seek>(zip: &mut zip::ZipArchive<R>, name: &str) -> Option<Vec<u8>> {
    let mut f = zip.by_name(name).ok()?;
    let mut buf = Vec::new();
    f.read_to_end(&mut buf).ok()?;
    Some(buf)
}

/// Map a blamed package to a mod id (longest matching prefix), else the package itself.
pub fn resolve_cause(package: &str, mods: &[(String, String)]) -> String {
    mods.iter()
        .filter(|(prefix, _)| package == prefix || package.starts_with(&format!("{prefix}.")))
        .max_by_key(|(prefix, _)| prefix.len())
        .map(|(_, id)| id.clone())
        .unwrap_or_else(|| package.to_string())
}

/// Blame from the crash report if there is one, else from the captured output tail.
pub fn likely_cause(report: Option<&Path>, output_tail: &[String], mods_dir: &Path) -> Option<String> {
    let text = report.and_then(|p| std::fs::read_to_string(p).ok()).unwrap_or_else(|| output_tail.join("\n"));
    let pkg = blame_package(&top_frames(&text, 25))?;
    Some(resolve_cause(&pkg, &mod_packages(mods_dir)))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;

    const REPORT: &str = "---- Minecraft Crash Report ----\nDescription: Rendering screen\n\njava.lang.NullPointerException: x\n\tat net.minecraft.client.gui.Gui.render(Gui.java:5)\n\tat com.example.coolmod.hud.Hud.draw(Hud.java:44)\n\tat com.example.coolmod.Mixin.hook(Mixin.java:1)\n\tat net.fabricmc.loader.Knot.main(Knot.java:1)\n\nA detailed walkthrough of the error\n\tat should.not.Appear.x(X.java:1)\n";

    #[test]
    fn frames_stop_at_walkthrough() {
        let f = top_frames(REPORT, 25);
        assert_eq!(f.len(), 4);
        assert_eq!(f[1], "com.example.coolmod.hud.Hud");
    }

    #[test]
    fn blames_first_non_vanilla_package() {
        let f = top_frames(REPORT, 25);
        assert_eq!(blame_package(&f).as_deref(), Some("com.example.coolmod.hud"));
        let only_mc = top_frames("\tat net.minecraft.A.b(A.java:1)\n\tat java.lang.Thread.run(Thread.java:1)", 25);
        assert_eq!(blame_package(&only_mc), None);
    }

    #[test]
    fn maps_package_to_mod_id_by_longest_prefix() {
        let mods = vec![
            ("com.example.coolmod".to_string(), "coolmod".to_string()),
            ("com.example.coolmod.hud".to_string(), "coolmod-hud".to_string()),
        ];
        assert_eq!(resolve_cause("com.example.coolmod.hud", &mods), "coolmod-hud");
        assert_eq!(resolve_cause("com.example.coolmod.other", &mods), "coolmod");
        assert_eq!(resolve_cause("org.unknown.pkg", &mods), "org.unknown.pkg");
    }

    #[test]
    fn reads_mod_packages_from_nested_jars() {
        let dir = tempfile::tempdir().unwrap();
        let mk = |entries: Vec<(&str, Vec<u8>)>| {
            let mut buf = std::io::Cursor::new(Vec::new());
            let mut w = zip::ZipWriter::new(&mut buf);
            for (n, d) in entries {
                w.start_file(n, zip::write::SimpleFileOptions::default()).unwrap();
                w.write_all(&d).unwrap();
            }
            w.finish().unwrap();
            buf.into_inner()
        };
        let inner = mk(vec![
            ("fabric.mod.json", br#"{"id":"inner","entrypoints":{"client":["org.inner.Main::init"]},"mixins":["inner.mixins.json"]}"#.to_vec()),
            ("inner.mixins.json", br#"{"package":"org.inner.mixin"}"#.to_vec()),
        ]);
        let outer = mk(vec![
            ("fabric.mod.json", br#"{"id":"outer","entrypoints":{"main":[{"value":"io.outer.Mod"}]}}"#.to_vec()),
            ("META-INF/jars/inner.jar", inner),
        ]);
        std::fs::write(dir.path().join("outer.jar"), outer).unwrap();
        let m = mod_packages(dir.path());
        assert!(m.contains(&("io.outer".into(), "outer".into())));
        assert!(m.contains(&("org.inner".into(), "inner".into())));
        assert_eq!(resolve_cause("org.inner.mixin", &m), "inner");
    }
}
