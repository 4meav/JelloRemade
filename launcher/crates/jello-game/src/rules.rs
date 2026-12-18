//! Mojang rule evaluation (`os`, `arch`, `versionRange`, `features`).
use std::cmp::Ordering;
use std::collections::HashMap;

use crate::model::{Argument, Rule};

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct OsInfo {
    /// `windows`, `osx` or `linux`.
    pub name: String,
    /// `x86_64`, `arm64` or `x86`.
    pub arch: String,
    /// Dotted OS version (`10.0.26300`), used by `versionRange` rules. `None` = unknown (rules pass).
    pub version: Option<String>,
}

impl OsInfo {
    pub fn detect() -> Self {
        let name = match std::env::consts::OS {
            "windows" => "windows",
            "macos" => "osx",
            _ => "linux",
        };
        let arch = match std::env::consts::ARCH {
            "aarch64" => "arm64",
            "x86" => "x86",
            _ => "x86_64",
        };
        Self {
            name: name.into(),
            arch: arch.into(),
            version: detect_windows_version(name),
        }
    }

    /// Key into Mojang's Java runtime `all.json`.
    pub fn runtime_platform(&self) -> &'static str {
        match (self.name.as_str(), self.arch.as_str()) {
            ("windows", "arm64") => "windows-arm64",
            ("windows", "x86") => "windows-x86",
            ("windows", _) => "windows-x64",
            ("osx", "arm64") => "mac-os-arm64",
            ("osx", _) => "mac-os",
            (_, "x86") => "linux-i386",
            _ => "linux",
        }
    }

    /// Where `java` sits inside one of Mojang's runtimes. The Mac runtimes are a JDK bundle, so there it is
    /// `jre.bundle/Contents/Home/bin/java`, not `bin/java`.
    pub fn java_exe_rel(&self) -> &'static str {
        match self.name.as_str() {
            "windows" => "bin/java.exe",
            "osx" => "jre.bundle/Contents/Home/bin/java",
            _ => "bin/java",
        }
    }

    pub fn classpath_sep(&self) -> &'static str {
        if self.name == "windows" { ";" } else { ":" }
    }
}

fn detect_windows_version(name: &str) -> Option<String> {
    if name != "windows" {
        return None;
    }
    let out = std::process::Command::new("cmd").args(["/c", "ver"]).output().ok()?;
    let text = String::from_utf8_lossy(&out.stdout);
    let start = text.find("Version ")? + "Version ".len();
    let rest = &text[start..];
    let end = rest.find(']')?;
    Some(rest[..end].trim().to_string())
}

/// Which `features` flags are on for this launch.
#[derive(Debug, Clone, Default)]
pub struct Features(pub HashMap<String, bool>);

impl Features {
    pub fn set(mut self, name: &str, on: bool) -> Self {
        self.0.insert(name.to_string(), on);
        self
    }
}

fn cmp_version(a: &str, b: &str) -> Ordering {
    let pa: Vec<u64> = a.split('.').map(|p| p.parse().unwrap_or(0)).collect();
    let pb: Vec<u64> = b.split('.').map(|p| p.parse().unwrap_or(0)).collect();
    for i in 0..pa.len().max(pb.len()) {
        let o = pa.get(i).unwrap_or(&0).cmp(pb.get(i).unwrap_or(&0));
        if o != Ordering::Equal {
            return o;
        }
    }
    Ordering::Equal
}

fn rule_matches(rule: &Rule, os: &OsInfo, features: &Features) -> bool {
    if let Some(r) = &rule.os {
        if r.name.as_ref().is_some_and(|n| n != &os.name) {
            return false;
        }
        if r.arch.as_ref().is_some_and(|a| a != &os.arch) {
            return false;
        }
        if let (Some(range), Some(ver)) = (&r.version_range, &os.version) {
            if range.min.as_ref().is_some_and(|m| cmp_version(ver, m) == Ordering::Less) {
                return false;
            }
            if range.max.as_ref().is_some_and(|m| cmp_version(ver, m) == Ordering::Greater) {
                return false;
            }
        }
    }
    if let Some(f) = &rule.features {
        for (k, want) in f {
            if features.0.get(k).copied().unwrap_or(false) != *want {
                return false;
            }
        }
    }
    true
}

/// No rules = allowed. Otherwise the last matching rule wins; nothing matching = disallowed.
pub fn allowed(rules: &[Rule], os: &OsInfo, features: &Features) -> bool {
    if rules.is_empty() {
        return true;
    }
    let mut result = false;
    for r in rules {
        if rule_matches(r, os, features) {
            result = r.action == "allow";
        }
    }
    result
}

/// Flatten arguments, dropping those whose rules don't apply.
pub fn expand_args(args: &[Argument], os: &OsInfo, features: &Features) -> Vec<String> {
    let mut out = Vec::new();
    for a in args {
        match a {
            Argument::Plain(s) => out.push(s.clone()),
            Argument::Ruled { rules, value } => {
                if allowed(rules, os, features) {
                    out.extend(value.to_vec());
                }
            }
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::model::VersionJson;

    fn win(version: &str) -> OsInfo {
        OsInfo { name: "windows".into(), arch: "x86_64".into(), version: Some(version.into()) }
    }

    fn args_of(json: &str) -> Vec<Argument> {
        serde_json::from_str(json).unwrap()
    }

    #[test]
    fn java_path_per_os() {
        let os = |name: &str, arch: &str| OsInfo { name: name.into(), arch: arch.into(), version: None };
        assert_eq!(os("windows", "x86_64").java_exe_rel(), "bin/java.exe");
        assert_eq!(os("osx", "arm64").java_exe_rel(), "jre.bundle/Contents/Home/bin/java");
        assert_eq!(os("osx", "x86_64").java_exe_rel(), "jre.bundle/Contents/Home/bin/java");
        assert_eq!(os("linux", "x86_64").java_exe_rel(), "bin/java");
        assert_eq!(os("osx", "arm64").runtime_platform(), "mac-os-arm64");
        assert_eq!(os("osx", "x86_64").runtime_platform(), "mac-os");
        assert_eq!(os("linux", "x86_64").runtime_platform(), "linux");
    }

    #[test]
    fn os_name_and_arch_rules() {
        let a = args_of(
            r#"[{"rules":[{"action":"allow","os":{"name":"osx"}}],"value":"-XstartOnFirstThread"},
                {"rules":[{"action":"allow","os":{"arch":"x86"}}],"value":["-Xss1M"]},
                {"rules":[{"action":"allow","os":{"name":"windows"}}],"value":"-Dwin"},
                "-Dalways"]"#,
        );
        let v = expand_args(&a, &win("10.0.26300"), &Features::default());
        assert_eq!(v, vec!["-Dwin", "-Dalways"]);
    }

    #[test]
    fn windows_version_range() {
        let a = args_of(
            r#"[{"rules":[{"action":"allow","os":{"name":"windows","versionRange":{"min":"10.0.17134"}}}],"value":["-XX:+UseZGC"]},
                {"rules":[{"action":"allow","os":{"name":"windows","versionRange":{"max":"10.0.17134"}}}],"value":["-XX:+UseG1GC"]}]"#,
        );
        assert_eq!(expand_args(&a, &win("10.0.26300"), &Features::default()), vec!["-XX:+UseZGC"]);
        assert_eq!(expand_args(&a, &win("10.0.10240"), &Features::default()), vec!["-XX:+UseG1GC"]);
    }

    #[test]
    fn features_and_disallow() {
        let a = args_of(
            r#"[{"rules":[{"action":"allow","features":{"is_demo_user":true}}],"value":"--demo"},
                {"rules":[{"action":"allow","features":{"has_custom_resolution":true}}],"value":["--width","${resolution_width}"]},
                {"rules":[{"action":"allow"},{"action":"disallow","os":{"name":"windows"}}],"value":"-Dnot-windows"}]"#,
        );
        let f = Features::default().set("has_custom_resolution", true);
        assert_eq!(expand_args(&a, &win("10.0.1"), &f), vec!["--width", "${resolution_width}"]);
    }

    #[test]
    fn parses_real_shape_with_default_user_jvm() {
        let v: VersionJson = serde_json::from_str(
            r#"{"id":"x","mainClass":"m","arguments":{"game":["--a"],"jvm":["-cp","${classpath}"],
                "default-user-jvm":[{"value":["-Xms2G","-Xmx4G"]}]}}"#,
        )
        .unwrap();
        assert_eq!(v.arguments.default_user_jvm.len(), 1);
    }
}
