//! Numbers and sizes the way the language in use writes them: `12,345` / `12.345` / `12 345`, `1.5 GB` /
//! `1,5 GB` / `1,5 Go`. A small formatter of our own, no ICU.
use super::{LANGUAGES, active};

/// A whole number with the language's thousands separator.
pub fn int(n: i64) -> String {
    int_in(active(), n)
}

pub fn int_in(lang: usize, n: i64) -> String {
    let l = &LANGUAGES[lang.min(LANGUAGES.len() - 1)];
    let digits = n.unsigned_abs().to_string();
    let mut out = String::with_capacity(digits.len() + 4);
    if n < 0 {
        out.push('-');
    }
    if digits.len() < 4 + l.min_group - 1 {
        out.push_str(&digits);
        return out;
    }
    let first = digits.len() % 3;
    for (i, c) in digits.chars().enumerate() {
        if i > 0 && (i + 3 - first) % 3 == 0 {
            out.push_str(l.group);
        }
        out.push(c);
    }
    out
}

/// `x` with `places` decimals (trailing zeros kept) and the language's decimal sign.
pub fn dec(x: f64, places: usize) -> String {
    dec_in(active(), x, places)
}

pub fn dec_in(lang: usize, x: f64, places: usize) -> String {
    let l = &LANGUAGES[lang.min(LANGUAGES.len() - 1)];
    let s = format!("{:.*}", places, x.abs());
    let (whole, frac) = s.split_once('.').unwrap_or((&s, ""));
    let mut out = if x < 0.0 && s.chars().any(|c| c.is_ascii_digit() && c != '0') { "-".to_string() } else { String::new() };
    out.push_str(&int_in(lang, whole.parse::<i64>().unwrap_or(0)));
    if !frac.is_empty() {
        out.push(l.decimal);
        out.push_str(frac);
    }
    out
}

/// One decimal, or none when it is whole: `1.5`, `2`.
pub fn short(x: f64) -> String {
    let r = (x * 10.0).round() / 10.0;
    if (r - r.round()).abs() < 1e-9 { dec(r, 0) } else { dec(r, 1) }
}

/// `1.5 GB`, `2 GB` ("Go" in French, "ГБ" in Russian).
pub fn gb(x: f64) -> String {
    crate::t!("unit.gb", n = short(x))
}

/// `512 MB`.
pub fn mb(x: f64) -> String {
    crate::t!("unit.mb", n = short(x))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::i18n::resolve;

    fn at(tag: &str) -> usize {
        resolve(tag).unwrap()
    }

    #[test]
    fn grouping_per_language() {
        assert_eq!(int_in(0, 0), "0");
        assert_eq!(int_in(0, 999), "999");
        assert_eq!(int_in(0, 1234), "1,234");
        assert_eq!(int_in(0, 12345), "12,345");
        assert_eq!(int_in(0, 1234567), "1,234,567");
        assert_eq!(int_in(0, -1234567), "-1,234,567");
        assert_eq!(int_in(at("de"), 12345), "12.345");
        assert_eq!(int_in(at("de"), 1234), "1.234");
        assert_eq!(int_in(at("es"), 1234), "1234");
        assert_eq!(int_in(at("es"), 12345), "12.345");
        assert_eq!(int_in(at("fr"), 12345), "12\u{a0}345");
        assert_eq!(int_in(at("pl"), 1234), "1234");
        assert_eq!(int_in(at("pl"), 123456), "123\u{a0}456");
        assert_eq!(int_in(at("ja"), 12345), "12,345");
    }

    #[test]
    fn decimals_per_language() {
        assert_eq!(dec_in(0, 1.5, 1), "1.5");
        assert_eq!(dec_in(at("de"), 1.5, 1), "1,5");
        assert_eq!(dec_in(at("de"), 12345.25, 2), "12.345,25");
        assert_eq!(dec_in(0, 2.0, 0), "2");
        assert_eq!(dec_in(0, -0.04, 1), "0.0");
    }
}
