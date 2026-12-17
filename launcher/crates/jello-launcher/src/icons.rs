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
    // Jello 6 auto-update (lucide-style paths, as on the boards)
    pub refresh: Icon,
    pub download: Icon,
    pub close: Icon,
    pub warn: Icon,
    pub undo: Icon,
    pub shield: Icon,
    pub folder: Icon,
    pub eye: Icon,
    pub pause: Icon,
    pub check_circle: Icon,
    /// The two release streams: the launcher (an app window) and the Jello client (a box).
    pub app: Icon,
    pub cube: Icon,
    // Jello plugins
    pub puzzle: Icon,
    pub alert: Icon,
    pub chevron_left: Icon,
    /// Release-note tiles: map, people, video camera, speech bubble.
    pub notes: [Icon; 4],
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
            refresh: n(&["M21 12a9 9 0 0 0-9-9 9.75 9.75 0 0 0-6.74 2.74L3 8", "M3 3v5h5", "M3 12a9 9 0 0 0 9 9 9.75 9.75 0 0 0 6.74-2.74L21 16", "M16 16h5v5"]),
            download: n(&["M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4", "M7 10l5 5 5-5", "M12 15V3"]),
            close: Icon::stroke(24.0, 2.0, &["M18 6 6 18", "M6 6l12 12"]),
            warn: n(&["M10.29 3.86 1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z", "M12 9v4", "M12 17h.01"]),
            undo: n(&["M9 14 4 9l5-5", "M4 9h10.5a5.5 5.5 0 0 1 0 11H11"]),
            shield: n(&["M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z", "M9 12l2 2 4-4"]),
            folder: n(&["M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z"]),
            eye: n(&["M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z", &circle(12.0, 12.0, 3.0)]),
            pause: Icon::stroke(24.0, 2.2, &["M9 5v14", "M15 5v14"]),
            check_circle: Icon::stroke(24.0, 2.0, &["M6.5 12.5l3.5 3.5L17.5 8.5"]),
            app: n(&["M6 4h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z", "M12 8.5v7", "M8.5 12h7"]),
            cube: n(&["M21 8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73l7 4a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16z", "M3.3 7 12 12l8.7-5", "M12 22V12"]),
            puzzle: Icon::stroke(24.0, 1.9, &["M19.44 7.85c-.05.32.06.65.29.88l1.57 1.57c.47.47.7 1.09.7 1.7s-.23 1.24-.7 1.71l-1.61 1.61a.98.98 0 0 1-.84.28c-.47-.07-.8-.48-.97-.93a2.5 2.5 0 1 0-3.21 3.22c.44.16.85.5.92.96a.98.98 0 0 1-.27.84l-1.61 1.61a2.4 2.4 0 0 1-3.41 0l-1.57-1.57a1.03 1.03 0 0 0-.88-.29c-.49.07-.84.5-1.02.97a2.5 2.5 0 1 1-3.24-3.24c.47-.18.9-.53.97-1.02a1.03 1.03 0 0 0-.29-.88l-1.57-1.57A2.4 2.4 0 0 1 2 12c0-.62.24-1.23.7-1.7L4.23 8.77c.24-.24.58-.35.92-.3.51.08.88.53 1.07 1.01a2.5 2.5 0 1 0 3.26-3.26c-.48-.2-.93-.56-1.01-1.07-.05-.34.06-.68.3-.92l1.53-1.53A2.4 2.4 0 0 1 12 2c.62 0 1.23.24 1.7.7l1.57 1.57c.23.23.56.34.88.29.49-.07.84-.5 1.02-.97a2.5 2.5 0 1 1 3.24 3.24c-.47.18-.9.53-.97 1.02z"]),
            alert: Icon::stroke(24.0, 2.0, &[&circle(12.0, 12.0, 9.0), "M12 8v4.5", "M12 16h.01"]),
            chevron_left: Icon::stroke(24.0, 2.0, &["M15 18l-6-6 6-6"]),
            notes: [
                n(&["M1 6v16l7-4 8 4 7-4V2l-7 4-8-4-7 4z", "M8 2v16", "M16 6v16"]),
                n(&["M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM22 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75"]),
                n(&["M23 7l-7 5 7 5V7z", "M3 5h11a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z"]),
                n(&["M21 11.5a8.38 8.38 0 0 1-.9 3.8 8.5 8.5 0 0 1-7.6 4.7 8.38 8.38 0 0 1-3.8-.9L3 21l1.9-5.7a8.38 8.38 0 0 1-.9-3.8 8.5 8.5 0 0 1 4.7-7.6 8.38 8.38 0 0 1 3.8-.9h.5a8.48 8.48 0 0 1 8 8v.5z"]),
            ],
        }
    }
}
