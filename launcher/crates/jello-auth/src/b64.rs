//! Just enough base64url to read the claims of the Minecraft access token.

pub(crate) fn decode_url(input: &str) -> Option<Vec<u8>> {
    let mut out = Vec::with_capacity(input.len() * 3 / 4);
    let (mut acc, mut bits) = (0u32, 0u32);
    for c in input.bytes() {
        let v = match c {
            b'A'..=b'Z' => c - b'A',
            b'a'..=b'z' => c - b'a' + 26,
            b'0'..=b'9' => c - b'0' + 52,
            b'-' | b'+' => 62,
            b'_' | b'/' => 63,
            b'=' => break,
            _ => return None,
        };
        acc = (acc << 6) | u32::from(v);
        bits += 6;
        if bits >= 8 {
            bits -= 8;
            out.push((acc >> bits) as u8);
            acc &= (1 << bits) - 1;
        }
    }
    Some(out)
}

#[cfg(test)]
mod tests {
    use super::decode_url;

    #[test]
    fn decodes_with_and_without_padding() {
        assert_eq!(decode_url("aGVsbG8").unwrap(), b"hello");
        assert_eq!(decode_url("aGVsbG8=").unwrap(), b"hello");
        assert_eq!(decode_url("_-8").unwrap(), [0xff, 0xef]);
        assert!(decode_url("a$b").is_none());
    }
}
