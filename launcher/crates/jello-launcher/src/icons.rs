//! The launcher's icon set: SVG paths copied from the mocks.
use jello_ui::Icon;
use jello_ui::icons::circle;

pub struct Icons {
    /// Play, Wardrobe, Skins, Screenshots, Mods, Logs
    pub nav: Vec<Icon>,
    pub play: Icon,
    pub chevron_down: Icon,
    pub chevron_right: Icon,
    pub chevron_updown: Icon,
    pub bell: Icon,
    pub cog: Icon,
    pub search: Icon,
    pub follow: Icon,
    pub check: Icon,
    pub pencil: Icon,
}

impl Icons {
    pub fn new() -> Icons {
        let n = |d: &[&str]| Icon::stroke(24.0, 1.7, d);
        Icons {
            nav: vec![
                Icon::fill(24.0, &["M7 4.5v15l13-7.5z"]),
                n(&["M8 3 3 7l3 3 2-1v12h8V9l2 1 3-3-5-4c0 2-2 3-4 3S8 5 8 3z"]),
                n(&["M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4 21c0-4 4-6 8-6s8 2 8 6"]),
                n(&["M4 7h4l2-3h4l2 3h4v12H4zM12 17a4 4 0 1 0 0-8 4 4 0 0 0 0 8z"]),
                n(&["M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z"]),
                n(&["M4 5h16v14H4zM8 10l3 2-3 2M13 15h4"]),
            ],
            play: Icon::stroke(24.0, 1.8, &["M7 4.5v15l13-7.5z"]),
            chevron_down: Icon::stroke(24.0, 2.2, &["M6 9l6 6 6-6"]),
            chevron_right: Icon::stroke(24.0, 2.4, &["M9 6l6 6-6 6"]),
            chevron_updown: Icon::stroke(24.0, 2.0, &["M8 9l4-4 4 4M8 15l4 4 4-4"]),
            bell: Icon::stroke(24.0, 1.8, &["M6 8a6 6 0 0 1 12 0c0 7 3 8 3 8H3s3-1 3-8M10 20a2 2 0 0 0 4 0"]),
            cog: Icon::stroke(
                24.0,
                1.8,
                &[
                    &circle(12.0, 12.0, 3.0),
                    "M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z",
                ],
            ),
            search: Icon::stroke(24.0, 2.2, &[&circle(11.0, 11.0, 7.0), "M20 20l-4-4"]),
            follow: Icon::stroke(24.0, 2.4, &["M12 4v15M6 13l6 6 6-6"]),
            check: Icon::stroke(24.0, 3.0, &["M5 12.5l4.5 4.5L19 7.5"]),
            pencil: Icon::stroke(24.0, 2.0, &["M4 20h4L19 9l-4-4L4 16zM13.5 6.5l4 4"]),
        }
    }
}
