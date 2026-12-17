//! The signed-in account's own Minecraft skin, read from and set on Mojang's profile service.
//!
//! - `GET  /minecraft/profile`: the account's skins (the `ACTIVE` one is worn) and capes.
//! - `POST /minecraft/profile/skins`: wear a new skin (multipart: `variant` classic or slim, and the PNG).
//!
//! **The token.** Each call carries the account's Minecraft access token (from `jello_auth`), sent only to
//! `api.minecraftservices.com`, never logged or shown. For development, `JELLO_SKINS_API=http://127.0.0.1:<port>`
//! points these calls at a local stand-in instead (plain loopback addresses only).
//!
//! **Images** are only downloaded from `textures.minecraft.net` (or that local stand-in).
use jello_auth::{Account, AuthConfig, AuthError, Authenticator, SecretStore};
use serde_json::Value;
use std::sync::Arc;
use std::time::Duration;

const MOJANG: &str = "https://api.minecraftservices.com";
const TEXTURES: &str = "https://textures.minecraft.net/";
const MAX_PNG: usize = 1024 * 1024;

/// What the account wears now.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Profile {
    pub name: String,
    /// `None`: a default skin (Steve, Alex and the others), nothing uploaded.
    pub skin: Option<Worn>,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Worn {
    pub png: Vec<u8>,
    pub slim: bool,
}

/// `JELLO_SKINS_API=http://127.0.0.1:8790`: a local stand-in for Mojang's profile service (development only).
pub fn local_api() -> Option<String> {
    let v = std::env::var("JELLO_SKINS_API").ok()?;
    let v = v.trim().trim_end_matches('/');
    let ok = ["http://127.0.0.1:", "http://localhost:", "http://[::1]:"].iter().any(|p| v.starts_with(p)) && !v[7..].contains(['/', '@', '?', '#']);
    ok.then(|| v.to_string())
}

fn api() -> String {
    local_api().unwrap_or_else(|| MOJANG.to_string())
}

fn client() -> Result<reqwest::Client, String> {
    reqwest::Client::builder()
        .timeout(Duration::from_secs(20))
        .user_agent("JelloLauncher")
        // a redirect could carry the token elsewhere
        .redirect(reqwest::redirect::Policy::none())
        .build()
        .map_err(|e| format!("Could not start a network request: {e}"))
}

fn net_err(e: reqwest::Error) -> String {
    if e.is_timeout() { "Mojang did not answer in time. Try again in a moment.".into() } else { "Could not reach Mojang. Check your internet connection.".into() }
}

fn status_err(s: u16) -> String {
    match s {
        401 | 403 => "Your Microsoft sign-in has expired. Sign in again to change your skin.".into(),
        429 => "Mojang asks to wait a little before another change. Try again in a minute.".into(),
        400 => "Mojang did not accept this skin. A skin is a 64 x 64 (or 64 x 32) PNG.".into(),
        s => format!("Mojang answered with an error ({s})."),
    }
}

/// A Minecraft access token for the account. In a `--snapshot` with a local stand-in, a dummy one.
pub async fn token(account: &Account, secrets: Arc<dyn SecretStore>, snapshot: bool) -> Result<String, String> {
    if snapshot {
        return local_api().map(|_| "snapshot".to_string()).ok_or_else(|| "Not in a snapshot.".to_string());
    }
    let auth = Authenticator::new(AuthConfig::from_env(), secrets);
    match auth.refresh(account).await {
        Ok(s) => Ok(s.access_token),
        Err(AuthError::SignInRequired) => Err("Your Microsoft sign-in has expired. Sign in again to see and change your skin.".into()),
        Err(e) => Err(e.user_message()),
    }
}

/// The account's profile: name and the skin it wears.
pub async fn fetch(token: &str) -> Result<Profile, String> {
    let http = client()?;
    let r = http.get(format!("{}/minecraft/profile", api())).bearer_auth(token).send().await.map_err(net_err)?;
    match r.status().as_u16() {
        200 => {}
        404 => return Err("This Microsoft account has no Minecraft profile yet.".into()),
        s => return Err(status_err(s)),
    }
    let v: Value = r.json().await.map_err(|_| "Mojang's answer was not understood.".to_string())?;
    let (name, active) = parse_profile(&v)?;
    let skin = match active {
        None => None,
        Some((url, slim)) => {
            let url = texture_url(&url).ok_or("Mojang pointed at an unexpected address, so the skin was not downloaded.")?;
            let r = http.get(&url).send().await.map_err(net_err)?;
            if !r.status().is_success() {
                return Err(format!("Your skin could not be downloaded ({}).", r.status().as_u16()));
            }
            let png = r.bytes().await.map_err(net_err)?;
            if png.len() > MAX_PNG {
                return Err("Your skin file is too big.".into());
            }
            Some(Worn { png: png.to_vec(), slim })
        }
    };
    Ok(Profile { name, skin })
}

/// Wear `png` on the account, then read the profile back (what Mojang now serves).
pub async fn upload(token: &str, png: &[u8], slim: bool) -> Result<Profile, String> {
    let http = client()?;
    let boundary = format!("jello-{:016x}", std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map_or(0, |d| d.as_nanos() as u64));
    let body = multipart(&boundary, if slim { "slim" } else { "classic" }, png);
    let r = http
        .post(format!("{}/minecraft/profile/skins", api()))
        .bearer_auth(token)
        .header(reqwest::header::CONTENT_TYPE, format!("multipart/form-data; boundary={boundary}"))
        .body(body)
        .send()
        .await
        .map_err(net_err)?;
    if !r.status().is_success() {
        return Err(status_err(r.status().as_u16()));
    }
    fetch(token).await
}

/// (name, the ACTIVE skin's address and whether it is slim).
fn parse_profile(v: &Value) -> Result<(String, Option<(String, bool)>), String> {
    let name = v["name"].as_str().filter(|n| !n.is_empty()).ok_or("Mojang's answer was not understood.")?.to_string();
    let active = v["skins"].as_array().and_then(|a| a.iter().find(|s| s["state"].as_str().is_some_and(|x| x.eq_ignore_ascii_case("active"))));
    let skin = active.and_then(|s| Some((s["url"].as_str()?.to_string(), s["variant"].as_str().is_some_and(|x| x.eq_ignore_ascii_case("slim")))));
    Ok((name, skin))
}

/// Only Mojang's texture host (made https), or the local stand-in's own address.
fn texture_url(url: &str) -> Option<String> {
    let url = url.replacen("http://textures.minecraft.net/", TEXTURES, 1);
    if url.starts_with(TEXTURES) {
        return Some(url);
    }
    let local = local_api()?;
    url.strip_prefix(&local).filter(|rest| rest.starts_with('/')).map(|_| url.clone())
}

fn multipart(boundary: &str, variant: &str, png: &[u8]) -> Vec<u8> {
    let mut b = Vec::with_capacity(png.len() + 400);
    b.extend_from_slice(format!("--{boundary}\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n{variant}\r\n").as_bytes());
    b.extend_from_slice(format!("--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n").as_bytes());
    b.extend_from_slice(png);
    b.extend_from_slice(format!("\r\n--{boundary}--\r\n").as_bytes());
    b
}

/// Do two skin PNGs show the same skin? Mojang serves its own copy of an uploaded file, so the pixels are
/// compared (fully transparent ones count as equal whatever their colour), 64 x 32 ones as they are.
pub fn same_pixels(a: &[u8], b: &[u8]) -> bool {
    let (Ok(a), Ok(b)) = (image::load_from_memory(a), image::load_from_memory(b)) else { return false };
    let (a, b) = (a.to_rgba8(), b.to_rgba8());
    a.dimensions() == b.dimensions() && a.pixels().zip(b.pixels()).all(|(p, q)| p == q || (p[3] == 0 && q[3] == 0))
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn png(w: u32, h: u32, c: [u8; 4]) -> Vec<u8> {
        let mut out = Vec::new();
        image::RgbaImage::from_pixel(w, h, image::Rgba(c)).write_to(&mut std::io::Cursor::new(&mut out), image::ImageFormat::Png).unwrap();
        out
    }

    #[test]
    fn the_active_skin_is_the_worn_one() {
        let v = json!({"id":"abc","name":"Nova_K","skins":[
            {"id":"1","state":"INACTIVE","url":"http://textures.minecraft.net/texture/old","variant":"CLASSIC"},
            {"id":"2","state":"ACTIVE","url":"http://textures.minecraft.net/texture/new","variant":"SLIM"}],"capes":[]});
        assert_eq!(parse_profile(&v).unwrap(), ("Nova_K".into(), Some(("http://textures.minecraft.net/texture/new".into(), true))));
        let v = json!({"id":"abc","name":"Nova_K","skins":[],"capes":[]});
        assert_eq!(parse_profile(&v).unwrap(), ("Nova_K".into(), None));
        assert!(parse_profile(&json!({"skins":[]})).is_err());
    }

    #[test]
    fn skins_come_only_from_mojangs_texture_host() {
        assert_eq!(texture_url("http://textures.minecraft.net/texture/abc").as_deref(), Some("https://textures.minecraft.net/texture/abc"));
        assert_eq!(texture_url("https://textures.minecraft.net/texture/abc").as_deref(), Some("https://textures.minecraft.net/texture/abc"));
        for bad in ["https://textures.minecraft.net.evil.com/x", "https://example.com/texture/abc", "ftp://textures.minecraft.net/x"] {
            assert_eq!(texture_url(bad), None, "{bad}");
        }
    }

    #[test]
    fn the_upload_is_a_multipart_form_with_the_variant_and_the_png() {
        let body = multipart("XyZ", "slim", b"\x89PNGdata");
        let text = String::from_utf8_lossy(&body);
        assert!(text.starts_with("--XyZ\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\nslim\r\n--XyZ\r\n"));
        assert!(text.contains("name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n\u{fffd}PNGdata\r\n--XyZ--\r\n"));
    }

    #[test]
    fn same_pixels_ignores_the_colour_of_clear_pixels() {
        assert!(same_pixels(&png(64, 64, [0, 0, 0, 0]), &png(64, 64, [9, 9, 9, 0])));
        assert!(same_pixels(&png(64, 64, [1, 2, 3, 255]), &png(64, 64, [1, 2, 3, 255])));
        assert!(!same_pixels(&png(64, 64, [1, 2, 3, 255]), &png(64, 64, [1, 2, 4, 255])));
        assert!(!same_pixels(&png(64, 64, [1, 2, 3, 255]), &png(64, 32, [1, 2, 3, 255])));
        assert!(!same_pixels(b"nope", &png(64, 64, [0, 0, 0, 0])));
    }

    /// Answers each request in turn on `l`; returns its address and what it was sent.
    fn stub(l: std::net::TcpListener, answers: Vec<(u16, &'static str, Vec<u8>)>) -> (String, std::sync::mpsc::Receiver<Vec<u8>>) {
        use std::io::{Read, Write};
        let addr = format!("http://{}", l.local_addr().unwrap());
        let (tx, rx) = std::sync::mpsc::channel();
        std::thread::spawn(move || {
            for (status, ctype, body) in answers {
                let Ok((mut s, _)) = l.accept() else { return };
                let mut req = Vec::new();
                let mut buf = [0u8; 65536];
                // the head, then the body by Content-Length
                loop {
                    let n = s.read(&mut buf).unwrap_or(0);
                    req.extend_from_slice(&buf[..n]);
                    if n == 0 {
                        break;
                    }
                    if let Some(end) = req.windows(4).position(|w| w == b"\r\n\r\n") {
                        let head = String::from_utf8_lossy(&req[..end]).to_ascii_lowercase();
                        let len = head.lines().find_map(|l| l.strip_prefix("content-length:")).and_then(|v| v.trim().parse::<usize>().ok()).unwrap_or(0);
                        if req.len() >= end + 4 + len {
                            break;
                        }
                    }
                }
                let _ = tx.send(req);
                let _ = write!(s, "HTTP/1.1 {status} X\r\nContent-Type: {ctype}\r\nContent-Length: {}\r\nConnection: close\r\n\r\n", body.len());
                let _ = s.write_all(&body);
            }
        });
        (addr, rx)
    }

    fn listener() -> (std::net::TcpListener, String) {
        let l = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
        let base = format!("http://{}", l.local_addr().unwrap());
        (l, base)
    }

    fn profile_json(base: &str, slim: bool) -> Vec<u8> {
        let v = if slim { "SLIM" } else { "CLASSIC" };
        format!(r#"{{"id":"abc","name":"Nova_K","skins":[{{"id":"2","state":"ACTIVE","url":"{base}/texture/x","variant":"{v}"}}],"capes":[]}}"#).into_bytes()
    }

    fn text(req: &[u8]) -> String {
        String::from_utf8_lossy(req).to_string()
    }

    // one test: JELLO_SKINS_API is process-wide
    #[tokio::test]
    async fn fetch_and_upload_against_a_stand_in() {
        let skin = png(64, 64, [10, 20, 30, 255]);
        let set = |a: &str| unsafe { std::env::set_var("JELLO_SKINS_API", a) };

        // the worn skin, read
        let (l, base) = listener();
        let (addr, sent) = stub(l, vec![(200, "application/json", profile_json(&base, true)), (200, "image/png", skin.clone())]);
        set(&addr);
        assert_eq!(fetch("tok").await.unwrap(), Profile { name: "Nova_K".into(), skin: Some(Worn { png: skin.clone(), slim: true }) });
        let head = text(&sent.recv().unwrap());
        assert!(head.starts_with("GET /minecraft/profile HTTP/1.1"), "{head}");
        assert!(head.to_ascii_lowercase().contains("authorization: bearer tok"));
        assert!(text(&sent.recv().unwrap()).starts_with("GET /texture/x HTTP/1.1"));

        // wearing one: the form goes up, then the profile is read back
        let other = png(64, 64, [200, 1, 1, 255]);
        let (l, base) = listener();
        let (addr, sent) = stub(l, vec![(200, "application/json", b"{}".to_vec()), (200, "application/json", profile_json(&base, false)), (200, "image/png", other.clone())]);
        set(&addr);
        assert_eq!(upload("tok", &other, false).await.unwrap().skin, Some(Worn { png: other.clone(), slim: false }));
        let post = sent.recv().unwrap();
        let head = text(&post);
        assert!(head.starts_with("POST /minecraft/profile/skins HTTP/1.1"), "{head}");
        assert!(head.contains("multipart/form-data; boundary=jello-"));
        assert!(head.contains("name=\"variant\"\r\n\r\nclassic\r\n"));
        assert!(post.windows(other.len()).any(|w| w == other.as_slice()));

        // a refused upload says why, and nothing is read back
        let (l, _) = listener();
        let (addr, _) = stub(l, vec![(400, "application/json", b"{}".to_vec())]);
        set(&addr);
        assert_eq!(upload("tok", &skin, false).await, Err(status_err(400)));
        let (l, _) = listener();
        let (addr, _) = stub(l, vec![(401, "application/json", b"{}".to_vec())]);
        set(&addr);
        assert!(fetch("tok").await.unwrap_err().contains("Sign in again"));

        // a texture somewhere else is never downloaded
        let (l, _) = listener();
        let (addr, _) = stub(l, vec![(200, "application/json", profile_json("https://example.com", true))]);
        set(&addr);
        assert!(fetch("tok").await.unwrap_err().contains("unexpected address"));
        unsafe { std::env::remove_var("JELLO_SKINS_API") };
    }
}
