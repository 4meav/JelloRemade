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
    // Jello Network (paths from the Jello 6 boards)
    /// Friends, Party, Cloud sync.
    pub network: [Icon; 3],
    pub eye_off: Icon,
    pub monitor: Icon,
    pub pin: Icon,
    pub sparkle: Icon,
    pub lock: Icon,
    pub crown: Icon,
    pub plus: Icon,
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
            network: [
                n(&["M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM22 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75"]),
                n(&["M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM19 8v6M22 11h-6"]),
                n(&["M18 10h-1.26A8 8 0 1 0 9 20h9a5 5 0 0 0 0-10z"]),
            ],
            eye_off: Icon::stroke(24.0, 1.8, &["M3 3l18 18M10.6 6.1A10 10 0 0 1 12 6c6 0 9.5 6 9.5 6a17 17 0 0 1-3.2 3.9M6.6 7.7A17 17 0 0 0 2.5 12S6 18 12 18a9.7 9.7 0 0 0 4.2-1"]),
            monitor: Icon::stroke(24.0, 1.8, &["M3 4h18v12H3zM8 20h8M12 16v4"]),
            pin: Icon::stroke(24.0, 1.8, &["M12 21s-7-6.2-7-11a7 7 0 0 1 14 0c0 4.8-7 11-7 11zM12 12a2 2 0 1 0 0-4 2 2 0 0 0 0 4z"]),
            sparkle: Icon::stroke(24.0, 1.8, &["M12 3l2 6 6 2-6 2-2 6-2-6-6-2 6-2z"]),
            lock: Icon::stroke(24.0, 1.8, &["M5 11h14v10H5zM8 11V7a4 4 0 0 1 8 0v4"]),
            crown: Icon::fill(24.0, &["M3 8l4 4 5-7 5 7 4-4-2 11H5z"]),
            plus: Icon::stroke(24.0, 2.0, &["M12 5v14M5 12h14"]),
        }
    }
}
