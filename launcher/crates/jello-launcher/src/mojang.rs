//! "Copy a player's skin": look a player up in Mojang's public profile services and fetch the skin PNG.
//!
//! **Network.** Nothing in this file runs by itself. `fetch_skin` is only called when the user presses "Copy skin" in
//! the dialog (which says what it contacts), or by the `--dev-lookup <name>` check. It sends only the name typed, to:
//! - `api.minecraftservices.com` (name -> id; `api.mojang.com` is the fallback),
//! - `sessionserver.mojang.com` (id -> textures property),
//! - `textures.minecraft.net` (the PNG; the address comes from the previous answer and is only followed when it is that host).
//!
//! No account, token or other data of the user is sent. Uploading a skin to the user's own Minecraft account is not done.
use serde_json::Value;
use std::time::Duration;

/// A copied skin, ready for `SkinLibrary::import_bytes`.
pub struct Fetched {
    pub name: String,
    pub png: Vec<u8>,
    pub slim: bool,
}

const MAX_PNG: usize = 1024 * 1024;

fn client() -> Result<reqwest::Client, String> {
    reqwest::Client::builder()
        .timeout(Duration::from_secs(12))
        .user_agent("JelloLauncher")
        .build()
        .map_err(|e| format!("could not start a network request: {e}"))
}

fn net_err(e: reqwest::Error) -> String {
    if e.is_timeout() {
        "Mojang did not answer in time. Try again in a moment.".into()
    } else {
        "Could not reach Mojang. Check your internet connection.".into()
    }
}

/// Minecraft names: 3 to 16 letters, digits and underscores (a few old accounts are shorter).
pub fn valid_name(n: &str) -> bool {
    (1..=16).contains(&n.len()) && n.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'_')
}

pub async fn fetch_skin(name: &str) -> Result<Fetched, String> {
    let name = name.trim();
    if !valid_name(name) {
        return Err("A Minecraft name is 1 to 16 letters, numbers or underscores.".into());
    }
    let http = client()?;
    let (id, real_name) = find_profile(&http, name).await?;

    let r = http
        .get(format!("https://sessionserver.mojang.com/session/minecraft/profile/{id}"))
        .send()
        .await
        .map_err(net_err)?;
    match r.status().as_u16() {
        200 => {}
        429 => return Err("Mojang asks to wait a little before another lookup. Try again in a minute.".into()),
        204 | 404 => return Err(format!("{name} has no profile.")),
        s => return Err(format!("Mojang answered with an error ({s}).")),
    }
    let profile: Value = r.json().await.map_err(|_| "Mojang's answer was not understood.".to_string())?;
    let value = profile["properties"]
        .as_array()
        .and_then(|a| a.iter().find(|p| p["name"] == "textures"))
        .and_then(|p| p["value"].as_str())
        .ok_or("That player has no skin information.")?;
    let textures: Value = serde_json::from_slice(&b64_decode(value).ok_or("Mojang's skin information was not understood.")?)
        .map_err(|_| "Mojang's skin information was not understood.".to_string())?;
    let skin = &textures["textures"]["SKIN"];
    // a player with no custom skin has none listed: the game shows Steve or Alex
    let url = skin["url"].as_str().ok_or_else(|| format!("{real_name} uses a default skin, so there is nothing to copy."))?;
    let slim = skin["metadata"]["model"] == "slim";
    let url = url.replacen("http://", "https://", 1);
    if !url.starts_with("https://textures.minecraft.net/") {
        return Err("Mojang pointed at an unexpected address, so the skin was not downloaded.".into());
    }
    let r = http.get(&url).send().await.map_err(net_err)?;
    if !r.status().is_success() {
        return Err(format!("The skin could not be downloaded ({}).", r.status().as_u16()));
    }
    let png = r.bytes().await.map_err(net_err)?;
    if png.len() > MAX_PNG {
        return Err("That skin file is too big.".into());
    }
    Ok(Fetched { name: real_name, png: png.to_vec(), slim })
}

/// Name -> (id, name as Mojang spells it).
async fn find_profile(http: &reqwest::Client, name: &str) -> Result<(String, String), String> {
    let urls = [
        format!("https://api.minecraftservices.com/minecraft/profile/lookup/name/{name}"),
        format!("https://api.mojang.com/users/profiles/minecraft/{name}"),
    ];
    let mut last = String::from("Could not look that player up.");
    for url in urls {
        let r = match http.get(&url).send().await {
            Ok(r) => r,
            Err(e) => {
                last = net_err(e);
                continue;
            }
        };
        match r.status().as_u16() {
            200 => {
                let v: Value = r.json().await.map_err(|_| "Mojang's answer was not understood.".to_string())?;
                let id = v["id"].as_str().filter(|s| s.len() == 32 && s.bytes().all(|b| b.is_ascii_hexdigit()));
                return match id {
                    Some(id) => Ok((id.to_string(), v["name"].as_str().unwrap_or(name).to_string())),
                    None => Err("Mojang's answer was not understood.".into()),
                };
            }
            204 | 404 => return Err(format!("No player is called {name}.")),
            429 => return Err("Mojang asks to wait a little before another lookup. Try again in a minute.".into()),
            s => last = format!("Mojang answered with an error ({s})."),
        }
    }
    Err(last)
}

fn b64_decode(s: &str) -> Option<Vec<u8>> {
    let mut out = Vec::with_capacity(s.len() * 3 / 4);
    let (mut acc, mut bits) = (0u32, 0u32);
    for b in s.bytes() {
        let v = match b {
            b'A'..=b'Z' => b - b'A',
            b'a'..=b'z' => b - b'a' + 26,
            b'0'..=b'9' => b - b'0' + 52,
            b'+' | b'-' => 62,
            b'/' | b'_' => 63,
            b'=' | b'\r' | b'\n' => continue,
            _ => return None,
        } as u32;
        acc = (acc << 6) | v;
        bits += 6;
        if bits >= 8 {
            bits -= 8;
            out.push((acc >> bits) as u8);
            acc &= (1 << bits) - 1;
        }
    }
    Some(out)
}
