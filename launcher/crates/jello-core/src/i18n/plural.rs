//! CLDR plural categories for whole numbers, for the languages Jello ships. i18next picks the key suffix
//! (`_one`, `_few`, ...) from these, so the rules here and in a translator's file must agree.

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord)]
pub enum Category {
    Zero,
    One,
    Two,
    Few,
    Many,
    Other,
}

impl Category {
    pub fn suffix(self) -> &'static str {
        match self {
            Category::Zero => "_zero",
            Category::One => "_one",
            Category::Two => "_two",
            Category::Few => "_few",
            Category::Many => "_many",
            Category::Other => "_other",
        }
    }

    pub const ALL: [Category; 6] = [Category::Zero, Category::One, Category::Two, Category::Few, Category::Many, Category::Other];
}

/// The category of the whole number `n` in language `tag` (the part before any `-` decides).
pub fn category(tag: &str, n: i64) -> Category {
    let i = n.unsigned_abs();
    let (m10, m100) = (i % 10, i % 100);
    match primary(tag) {
        "ja" | "zh" | "ko" => Category::Other,
        // 0 and 1 are both singular ("0 élément", "0 item" in Brazil); millions take "de" (many)
        "fr" | "pt" => {
            if i <= 1 {
                Category::One
            } else if i % 1_000_000 == 0 {
                Category::Many
            } else {
                Category::Other
            }
        }
        "es" | "it" => {
            if i == 1 {
                Category::One
            } else if i != 0 && i % 1_000_000 == 0 {
                Category::Many
            } else {
                Category::Other
            }
        }
        "pl" => {
            if i == 1 {
                Category::One
            } else if (2..=4).contains(&m10) && !(12..=14).contains(&m100) {
                Category::Few
            } else {
                Category::Many
            }
        }
        "ru" | "uk" => {
            if m10 == 1 && m100 != 11 {
                Category::One
            } else if (2..=4).contains(&m10) && !(12..=14).contains(&m100) {
                Category::Few
            } else {
                Category::Many
            }
        }
        // en, de, nl, sv, tr ...
        _ => {
            if i == 1 {
                Category::One
            } else {
                Category::Other
            }
        }
    }
}

/// The forms a translation of a plural key must have in `tag` (`_other` always: i18next falls back to it).
pub fn required(tag: &str) -> &'static [Category] {
    match primary(tag) {
        "ja" | "zh" | "ko" => &[Category::Other],
        "pl" | "ru" | "uk" => &[Category::One, Category::Few, Category::Many, Category::Other],
        _ => &[Category::One, Category::Other],
    }
}

fn primary(tag: &str) -> &str {
    tag.split(['-', '_']).next().unwrap_or(tag)
}

#[cfg(test)]
mod tests {
    use super::Category::*;
    use super::*;

    #[test]
    fn english_and_german() {
        for t in ["en", "de"] {
            assert_eq!(category(t, 0), Other);
            assert_eq!(category(t, 1), One);
            assert_eq!(category(t, 2), Other);
            assert_eq!(category(t, 21), Other);
        }
    }

    #[test]
    fn french_and_brazilian_count_zero_as_one() {
        for t in ["fr", "pt-BR"] {
            assert_eq!(category(t, 0), One);
            assert_eq!(category(t, 1), One);
            assert_eq!(category(t, 2), Other);
            assert_eq!(category(t, 1_000_000), Many);
        }
        assert_eq!(category("es", 0), Other);
        assert_eq!(category("es", 1), One);
        assert_eq!(category("es", 2_000_000), Many);
    }

    #[test]
    fn polish() {
        let want = [(1, One), (2, Few), (4, Few), (5, Many), (11, Many), (12, Many), (14, Many), (21, Many), (22, Few), (25, Many), (102, Few), (112, Many), (0, Many)];
        for (n, c) in want {
            assert_eq!(category("pl", n), c, "{n}");
        }
    }

    #[test]
    fn russian() {
        let want = [(1, One), (21, One), (101, One), (11, Many), (111, Many), (2, Few), (3, Few), (24, Few), (12, Many), (5, Many), (0, Many), (20, Many)];
        for (n, c) in want {
            assert_eq!(category("ru", n), c, "{n}");
        }
    }

    #[test]
    fn cjk_has_one_form() {
        for n in [0, 1, 2, 100] {
            assert_eq!(category("ja", n), Other);
            assert_eq!(category("zh-Hans", n), Other);
        }
    }
}
