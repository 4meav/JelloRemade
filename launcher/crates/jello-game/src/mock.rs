//! In-process HTTP mock of Mojang's and Fabric's endpoints, for tests and `examples/mock_install.rs`.
//! Speaks just enough HTTP/1.1 (GET, Range, Content-Length, Connection: close).
use std::collections::{HashMap, HashSet};
use std::sync::{Arc, Mutex};

use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::TcpListener;

use crate::download::sha1_bytes;
use crate::install::Endpoints;

#[derive(Default)]
struct State {
    routes: HashMap<String, Vec<u8>>,
    hits: HashMap<String, usize>,
    ranges: Vec<(String, String)>,
    fail_once: HashSet<String>,
    truncate_once: HashSet<String>,
    corrupt_once: HashSet<String>,
}

#[derive(Clone)]
pub struct MockServer {
    pub base: String,
    state: Arc<Mutex<State>>,
}

impl MockServer {
    pub async fn start() -> MockServer {
        let listener = TcpListener::bind("127.0.0.1:0").await.expect("bind");
        let base = format!("http://{}", listener.local_addr().unwrap());
        let state = Arc::new(Mutex::new(State::default()));
        let st = state.clone();
        tokio::spawn(async move {
            loop {
                let Ok((sock, _)) = listener.accept().await else { break };
                let st = st.clone();
                tokio::spawn(async move {
                    let _ = serve(sock, st).await;
                });
            }
        });
        MockServer { base, state }
    }

    pub fn add(&self, path: &str, data: impl Into<Vec<u8>>) {
        self.state.lock().unwrap().routes.insert(path.to_string(), data.into());
    }
    pub fn url(&self, path: &str) -> String {
        format!("{}{path}", self.base)
    }
    pub fn hits(&self, path: &str) -> usize {
        *self.state.lock().unwrap().hits.get(path).unwrap_or(&0)
    }
    pub fn total_hits(&self) -> usize {
        self.state.lock().unwrap().hits.values().sum()
    }
    /// `(path, Range header)` of every ranged request so far.
    pub fn range_requests(&self) -> Vec<(String, String)> {
        self.state.lock().unwrap().ranges.clone()
    }
    /// Next request for `path` answers 500.
    pub fn fail_once(&self, path: &str) {
        self.state.lock().unwrap().fail_once.insert(path.into());
    }
    /// Next full request for `path` sends half the body, then drops the connection.
    pub fn truncate_once(&self, path: &str) {
        self.state.lock().unwrap().truncate_once.insert(path.into());
    }
    /// Next request for `path` serves flipped bytes (bad checksum).
    pub fn corrupt_once(&self, path: &str) {
        self.state.lock().unwrap().corrupt_once.insert(path.into());
    }
    pub fn reset_hits(&self) {
        let mut s = self.state.lock().unwrap();
        s.hits.clear();
        s.ranges.clear();
    }

    pub fn endpoints(&self) -> Endpoints {
        Endpoints {
            version_manifest: self.url("/mc/version_manifest_v2.json"),
            runtime_index: self.url("/runtime/all.json"),
            assets_base: self.url("/assets/"),
            libraries_base: self.url("/libs/"),
            fabric_meta: self.url("/fabric"),
            fabric_maven: self.url("/fabricmaven/"),
        }
    }
}

async fn serve(mut sock: tokio::net::TcpStream, st: Arc<Mutex<State>>) -> std::io::Result<()> {
    let mut buf = Vec::new();
    let mut tmp = [0u8; 2048];
    while !buf.windows(4).any(|w| w == b"\r\n\r\n") {
        let n = sock.read(&mut tmp).await?;
        if n == 0 {
            return Ok(());
        }
        buf.extend_from_slice(&tmp[..n]);
    }
    let head = String::from_utf8_lossy(&buf).to_string();
    let first = head.lines().next().unwrap_or("");
    let is_head = first.starts_with("HEAD ");
    let path = first.split_whitespace().nth(1).unwrap_or("/").to_string();
    let range = head
        .lines()
        .find_map(|l| l.to_ascii_lowercase().starts_with("range:").then(|| l.split_once(':').unwrap().1.trim().to_string()));

    enum Reply {
        NotFound,
        Fail,
        Body { data: Vec<u8>, start: usize, truncate: bool },
    }
    let reply = {
        let mut s = st.lock().unwrap();
        *s.hits.entry(path.clone()).or_default() += 1;
        if let Some(r) = &range {
            s.ranges.push((path.clone(), r.clone()));
        }
        if s.fail_once.remove(&path) {
            Reply::Fail
        } else if let Some(data) = s.routes.get(&path).cloned() {
            let mut data = data;
            if s.corrupt_once.remove(&path) && !data.is_empty() {
                data[0] ^= 0xff;
            }
            let start = range
                .as_deref()
                .and_then(|r| r.strip_prefix("bytes="))
                .and_then(|r| r.split('-').next())
                .and_then(|n| n.parse::<usize>().ok())
                .unwrap_or(0);
            let truncate = start == 0 && s.truncate_once.remove(&path);
            Reply::Body { data, start, truncate }
        } else {
            Reply::NotFound
        }
    };
    match reply {
        Reply::NotFound => sock.write_all(b"HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").await?,
        Reply::Fail => sock.write_all(b"HTTP/1.1 500 Internal Server Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").await?,
        Reply::Body { data, start, truncate } => {
            let total = data.len();
            if start > total {
                sock.write_all(b"HTTP/1.1 416 Range Not Satisfiable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").await?;
                return Ok(());
            }
            let body = &data[start..];
            let status = if start > 0 {
                format!(
                    "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes {start}-{}/{total}\r\n",
                    total.saturating_sub(1)
                )
            } else {
                "HTTP/1.1 200 OK\r\n".to_string()
            };
            sock.write_all(format!("{status}Content-Length: {}\r\nConnection: close\r\n\r\n", body.len()).as_bytes()).await?;
            if is_head {
                return Ok(());
            }
            if truncate {
                sock.write_all(&body[..body.len() / 2]).await?;
                sock.flush().await?;
                return Ok(()); // drop mid-body
            }
            sock.write_all(body).await?;
        }
    }
    sock.flush().await?;
    let _ = sock.shutdown().await;
    Ok(())
}

/// What `build_world` put on the server.
pub struct World {
    pub client_jar_len: usize,
    pub library_count: usize,
    pub asset_count: usize,
    pub runtime_file_count: usize,
    pub total_game_bytes: u64,
    pub total_java_bytes: u64,
}

/// A small, self-consistent Mojang + Fabric universe at `mc_version` with correct hashes.
/// `main_class` is what the (fake) client jar's version JSON points at.
pub fn build_world(srv: &MockServer, mc_version: &str, client_jar: Vec<u8>, main_class: &str) -> World {
    use serde_json::json;
    let mut total_game = 0u64;
    let mut total_java = 0u64;

    // Libraries (one with an OS rule that must be skipped on Windows).
    let libs: Vec<(&str, &str, Vec<u8>, bool)> = vec![
        ("com/example/liba/1.0/liba-1.0.jar", "com.example:liba:1.0", vec![1u8; 70_000], true),
        ("com/example/libb/2.0/libb-2.0.jar", "com.example:libb:2.0", vec![2u8; 3_000], true),
        ("com/example/native/1.0/native-1.0-natives-linux.jar", "com.example:native:1.0:natives-linux", vec![3u8; 500], false),
    ];
    let mut libraries = Vec::new();
    for (path, name, data, win) in &libs {
        srv.add(&format!("/libs/{path}"), data.clone());
        let mut l = json!({"name": name, "downloads": {"artifact": {"path": path, "sha1": sha1_bytes(data), "size": data.len(), "url": srv.url(&format!("/libs/{path}"))}}});
        if !win {
            l["rules"] = json!([{"action": "allow", "os": {"name": "linux"}}]);
        } else {
            total_game += data.len() as u64;
        }
        libraries.push(l);
    }

    // Assets.
    let mut objects = serde_json::Map::new();
    let mut asset_count = 0;
    for i in 0..40u32 {
        let data: Vec<u8> = (0..(200 + i * 37)).map(|b| (b as u8).wrapping_add(i as u8)).collect();
        let h = sha1_bytes(&data);
        srv.add(&format!("/assets/{}/{h}", &h[..2]), data.clone());
        objects.insert(format!("assets/obj{i}.bin"), json!({"hash": h, "size": data.len()}));
        total_game += data.len() as u64;
        asset_count += 1;
    }
    let index = serde_json::to_vec(&json!({"objects": objects})).unwrap();
    srv.add("/idx/34.json", index.clone());

    total_game += client_jar.len() as u64;
    srv.add("/client.jar", client_jar.clone());

    let version = json!({
        "id": mc_version, "type": "release", "mainClass": main_class,
        "javaVersion": {"component": "java-runtime-epsilon", "majorVersion": 25},
        "assetIndex": {"id": "34", "sha1": sha1_bytes(&index), "size": index.len(), "totalSize": 0, "url": srv.url("/idx/34.json")},
        "downloads": {"client": {"sha1": sha1_bytes(&client_jar), "size": client_jar.len(), "url": srv.url("/client.jar")}},
        "libraries": libraries,
        "arguments": {
            "default-user-jvm": [{"value": ["-Xms2G", "-Xmx4G"]}],
            "jvm": ["-Djava.library.path=${natives_directory}/java", "-cp", "${classpath}"],
            "game": ["--username", "${auth_player_name}", "--version", "${version_name}", "--gameDir", "${game_directory}",
                     "--assetsDir", "${assets_root}", "--assetIndex", "${assets_index_name}", "--uuid", "${auth_uuid}",
                     "--accessToken", "${auth_access_token}", "--xuid", "${auth_xuid}"]
        }
    });
    let vbytes = serde_json::to_vec(&version).unwrap();
    srv.add(&format!("/v/{mc_version}.json"), vbytes.clone());
    srv.add(
        "/mc/version_manifest_v2.json",
        serde_json::to_vec(&json!({"versions": [{"id": mc_version, "type": "release", "url": srv.url(&format!("/v/{mc_version}.json")), "sha1": sha1_bytes(&vbytes)}]})).unwrap(),
    );

    // Java runtime (platform keys for every OS so the mock works anywhere).
    let rt_files: Vec<(&str, Vec<u8>, bool)> = vec![
        ("bin/java.exe", vec![9u8; 5000], true),
        ("bin/java", vec![9u8; 5000], true),
        ("jre.bundle/Contents/Home/bin/java", vec![9u8; 5000], true),
        ("lib/modules", vec![7u8; 120_000], false),
        ("lib/jvm.cfg", b"-server KNOWN\n".to_vec(), false),
    ];
    let mut files = serde_json::Map::new();
    files.insert("bin".into(), json!({"type": "directory"}));
    files.insert("lib".into(), json!({"type": "directory"}));
    for (rel, data, exec) in &rt_files {
        let h = sha1_bytes(data);
        srv.add(&format!("/rt/{h}/{}", rel.replace('/', "_")), data.clone());
        files.insert(rel.to_string(), json!({"type": "file", "executable": exec, "downloads": {"raw": {"sha1": h, "size": data.len(), "url": srv.url(&format!("/rt/{h}/{}", rel.replace('/', "_")))}}}));
        total_java += data.len() as u64;
    }
    let rm = serde_json::to_vec(&json!({"files": files})).unwrap();
    srv.add("/rt/manifest.json", rm.clone());
    let entry = json!([{"manifest": {"sha1": sha1_bytes(&rm), "size": rm.len(), "url": srv.url("/rt/manifest.json")}, "version": {"name": "25.0.5.1-1"}}]);
    let mut all = serde_json::Map::new();
    for plat in ["windows-x64", "windows-arm64", "windows-x86", "mac-os", "mac-os-arm64", "linux", "linux-i386"] {
        all.insert(plat.into(), json!({"java-runtime-epsilon": entry}));
    }
    srv.add("/runtime/all.json", serde_json::to_vec(&all).unwrap());

    // Fabric: loader list, profile, and a loader jar with only a .sha1 file beside it.
    srv.add(
        &format!("/fabric/v2/versions/loader/{mc_version}"),
        serde_json::to_vec(&json!([{"loader": {"version": "0.99.9", "stable": false}}, {"loader": {"version": "0.20.1", "stable": true}}, {"loader": {"version": "0.20.0", "stable": true}}])).unwrap(),
    );
    let loader_jar = vec![5u8; 9_000];
    srv.add("/fabricmaven/net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar", loader_jar.clone());
    srv.add("/fabricmaven/net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar.sha1", sha1_bytes(&loader_jar).into_bytes());
    let asm = vec![6u8; 4_000];
    srv.add("/fabricmaven/org/ow2/asm/asm/9.10.1/asm-9.10.1.jar", asm.clone());
    total_game += (loader_jar.len() + asm.len()) as u64;
    // Fabric API builds for two Minecraft versions.
    srv.add("/fabricmaven/net/fabricmc/fabric-api/fabric-api/maven-metadata.xml", format!("<metadata><versioning><versions><version>0.1.0+1.0</version><version>0.2.0+{mc_version}</version><version>0.3.0+{mc_version}</version><version>0.4.0+9.9</version></versions></versioning></metadata>"));
    for v in ["0.2.0", "0.3.0"] {
        let jar: Vec<u8> = format!("fabric-api {v}").into_bytes();
        let p = format!("/fabricmaven/net/fabricmc/fabric-api/fabric-api/{v}%2B{mc_version}/fabric-api-{v}%2B{mc_version}.jar");
        srv.add(&format!("{p}.sha1"), sha1_bytes(&jar).into_bytes());
        srv.add(&p, jar);
    }
    total_game += "fabric-api 0.3.0".len() as u64; // the default (Latest) install fetches this one
    let profile = json!({
        "id": format!("fabric-loader-0.20.1-{mc_version}"), "inheritsFrom": mc_version, "type": "release",
        "mainClass": main_class,
        "arguments": {"game": [], "jvm": ["-DFabricMcEmu= net.minecraft.client.main.Main "]},
        "libraries": [
            {"name": "org.ow2.asm:asm:9.10.1", "url": srv.url("/fabricmaven/"), "sha1": sha1_bytes(&asm), "size": asm.len()},
            {"name": "net.fabricmc:fabric-loader:0.20.1", "url": srv.url("/fabricmaven/")}
        ]
    });
    srv.add(&format!("/fabric/v2/versions/loader/{mc_version}/0.20.1/profile/json"), serde_json::to_vec(&profile).unwrap());

    World {
        client_jar_len: client_jar.len(),
        library_count: libs.iter().filter(|l| l.3).count() + 2,
        asset_count,
        runtime_file_count: rt_files.len(),
        total_game_bytes: total_game,
        total_java_bytes: total_java,
    }
}
