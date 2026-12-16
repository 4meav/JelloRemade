//! Checks on everything a player types that other players see.

use jello_network_proto::party::LaunchProfile;
use jello_network_proto::social::ServerRef;

use crate::error::{Error, Result};

pub fn mc_name(name: &str) -> bool {
    (1..=16).contains(&name.len()) && name.chars().all(|c| c.is_ascii_alphanumeric() || c == '_')
}

/// Without control characters and `§` formatting codes, trimmed. `None` when nothing is left or it is too long.
pub fn clean_text(text: &str, max_chars: usize) -> Option<String> {
    let cleaned: String = text
        .chars()
        .map(|c| if matches!(c, '\n' | '\t' | '\r') { ' ' } else { c })
        .filter(|c| !c.is_control() && *c != '§' && !is_bidi_control(*c))
        .collect();
    let cleaned = cleaned.trim();
    let len = cleaned.chars().count();
    (len > 0 && len <= max_chars).then(|| cleaned.to_string())
}

/// Characters that reorder the text around them.
fn is_bidi_control(c: char) -> bool {
    matches!(c, '\u{200e}' | '\u{200f}' | '\u{202a}'..='\u{202e}' | '\u{2066}'..='\u{2069}')
}

pub fn text(value: &str, max_chars: usize, what: &str) -> Result<String> {
    clean_text(value, max_chars).ok_or_else(|| Error::bad(format!("{what} must be 1 to {max_chars} characters")))
}

/// Host, `host:port` or an IP address: nothing a shell or a URL could read as more than that.
pub fn address(value: &str) -> Result<String> {
    let value = value.trim();
    let ok = (1..=261).contains(&value.len())
        && !value.starts_with('-')
        && value
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '-' | '_' | ':' | '[' | ']'));
    ok.then(|| value.to_string()).ok_or_else(|| Error::bad("That is not a server address"))
}

pub fn server(value: &ServerRef) -> Result<ServerRef> {
    Ok(ServerRef {
        address: address(&value.address)?,
        name: value.name.as_deref().and_then(|n| clean_text(n, 64)),
    })
}

/// A resource location such as `minecraft:overworld`.
pub fn dimension(value: &str) -> Result<String> {
    let part = |s: &str, slash: bool| {
        !s.is_empty()
            && s.chars().all(|c| {
                c.is_ascii_lowercase() || c.is_ascii_digit() || matches!(c, '_' | '.' | '-') || (slash && c == '/')
            })
    };
    let ok = value.len() <= 128
        && value
            .split_once(':')
            .is_some_and(|(ns, path)| part(ns, false) && part(path, true));
    ok.then(|| value.to_string()).ok_or_else(|| Error::bad("That is not a dimension"))
}

pub fn profile(value: &LaunchProfile) -> Result<LaunchProfile> {
    Ok(LaunchProfile {
        name: text(&value.name, 64, "The profile name")?,
        version: text(&value.version, 32, "The version")?,
        client: value.client,
    })
}

pub fn sha256_hex(value: &str) -> bool {
    value.len() == 64 && value.bytes().all(|b| b.is_ascii_digit() || (b'a'..=b'f').contains(&b))
}
