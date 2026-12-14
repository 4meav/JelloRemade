//! Fake data for the first three screens. Real data arrives when the other lanes are wired in.

pub const NAV: [&str; 5] = ["Play", "Wardrobe", "Skins", "Screenshots", "Mods"];

pub struct Profile {
    pub name: &'static str,
    pub mode: &'static str,
    pub dot: u32,
}

pub const PROFILES: [Profile; 3] = [
    Profile { name: "Default", mode: "Jello", dot: 0x5aa9ff },
    Profile { name: "PvP", mode: "Legit", dot: 0xff9a5a },
    Profile { name: "Building", mode: "Jello", dot: 0x7ee8c6 },
];

pub const ACCOUNT_NAME: &str = "[account name]";

// ---- settings ---------------------------------------------------------------------------------

pub enum RowKind {
    Seg(&'static [&'static str], usize),
    Toggle(bool),
    Text(&'static str),
}

pub struct Row {
    pub name: &'static str,
    pub hint: &'static str,
    pub kind: RowKind,
}

pub const SETTINGS_TABS: [&str; 6] = ["General", "Game", "Java", "Accounts", "Updates", "About"];

fn seg(name: &'static str, hint: &'static str, opts: &'static [&'static str], on: usize) -> Row {
    Row { name, hint, kind: RowKind::Seg(opts, on) }
}
fn tog(name: &'static str, hint: &'static str, on: bool) -> Row {
    Row { name, hint, kind: RowKind::Toggle(on) }
}
fn txt(name: &'static str, hint: &'static str, v: &'static str) -> Row {
    Row { name, hint, kind: RowKind::Text(v) }
}

pub fn settings_pages() -> Vec<Vec<Row>> {
    vec![
        vec![
            seg("While you play", "What the launcher does once the game starts", &["Hide", "Close", "Stay open"], 0),
            seg("Glass", "How see-through panels are", &["Clear", "Tinted"], 0),
            seg("Motion", "Animations in the launcher", &["Full", "Reduced"], 0),
            tog("Open Jello when your computer starts", "Starts hidden in the tray", false),
            txt("Language", "Follows your system", "English"),
            txt("Game folder", "Worlds, packs and screenshots", "Change…"),
        ],
        vec![
            txt("Memory", "Used by profiles that do not set their own", "6 GB"),
            seg("Window", "How the game opens", &["Window", "Full screen"], 0),
            txt("Window size", "When not full screen", "1280 × 720"),
            tog("Open Logs when the game starts", "Shows what the game prints while it runs", false),
        ],
        vec![
            txt("Java", "Jello includes the right Java for each version", "Included (25)"),
            txt("Java arguments", "For experts only", "Default"),
            txt("Use my own Java", "Pick an installed Java instead", "Choose…"),
        ],
        vec![
            txt("[account name]", "Microsoft account · signed in", "Sign out"),
            txt("Add another account", "Switch between them from the sidebar", "Add…"),
        ],
        vec![
            seg("Update channel", "Beta gets new features first", &["Stable", "Beta"], 0),
            tog("Update in the background", "Installs when you next press Play", true),
            txt("Jello Launcher", "You have the latest version", "[version]"),
        ],
        vec![
            txt("Jello Launcher", "Native app, no browser engine inside", "[version]"),
            txt("Credits and licences", "Jello and the mods built into it", "Open"),
            txt("Clear downloaded files", "Frees space; files download again when needed", "Clear…"),
        ],
    ]
}

// ---- logs --------------------------------------------------------------------------------------

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Level {
    Info,
    Warn,
    Error,
}

pub struct LogLine {
    pub time: &'static str,
    pub level: Level,
    pub src: &'static str,
    pub msg: &'static str,
    /// Stack-trace continuation of the previous line.
    pub cont: bool,
}

const fn l(time: &'static str, level: Level, src: &'static str, msg: &'static str) -> LogLine {
    LogLine { time, level, src, msg, cont: false }
}
const fn c(level: Level, msg: &'static str) -> LogLine {
    LogLine { time: "", level, src: "", msg, cont: true }
}

use Level::{Error as E, Info as I, Warn as W};

pub const RUN_LABELS: [&str; 3] = ["This run", "Yesterday 18:02", "Yesterday 16:40"];

pub fn run_lines(run: usize) -> Vec<LogLine> {
    match run {
        0 => vec![
            l("21:14:02", I, "main", "Loading Minecraft 26.3 with Fabric Loader 0.18.1"),
            l("21:14:02", I, "FabricLoader", "Loading 31 mods: jello 5.1, sodium, lithium, ferritecore, immediatelyfast, continuity, entity_texture_features, …"),
            l("21:14:03", I, "Jello", "Jello 5.1 for 26.3 starting"),
            l("21:14:03", I, "Jello/Cosmetics", "Wardrobe loaded: Cape \"Aurora\", Halo, Pet \"Fox\""),
            l("21:14:04", W, "mixin", "Optional mixin skipped: Iris is not installed (from Entity Texture Features)"),
            l("21:14:05", I, "Sodium", "Renderer ready: OpenGL 4.6, NVIDIA GeForce RTX [model]"),
            l("21:14:07", I, "SoundEngine", "Sound engine started"),
            l("21:14:08", I, "Jello", "Signed in as [account name]"),
            l("21:14:31", I, "Server", "Connecting to [server address]"),
            l("21:14:32", I, "Jello/Skins", "Skin \"Summer\" is in use"),
            l("21:14:33", W, "ClientPacketListener", "Unknown custom payload: example:hello"),
            l("21:15:10", I, "Jello/Screenshots", "Saved screenshot 2026-12-13_21.15.10.png"),
            l("21:16:44", I, "Chat", "[System] Welcome back, [account name]"),
            l("21:17:02", W, "Lithium", "Collision override active: movement checks use vanilla code"),
            l("21:18:20", I, "Jello/Emotes", "Played emote \"Wave\""),
        ],
        1 => vec![
            l("18:02:11", I, "main", "Loading Minecraft 26.3 with Fabric Loader 0.18.1"),
            l("18:02:12", I, "FabricLoader", "Loading 32 mods: jello 5.1, … [mod name] 2.0"),
            l("18:02:20", I, "Server", "Loading world \"[world name]\""),
            l("18:02:24", E, "Render thread", "Exception in render loop: java.lang.NullPointerException"),
            c(E, "at [mod package].RenderHook.onRender(RenderHook.java:88)"),
            c(E, "at net.minecraft.client.renderer.GameRenderer.render(GameRenderer.java:1042)"),
            l("18:02:24", E, "Minecraft", "Game crashed. Report saved to crash-reports/crash-2026-12-12_18.02.24-client.txt"),
            l("18:02:24", I, "Jello", "Most likely cause: [mod name] (a mod you added)"),
        ],
        _ => vec![
            l("16:40:00", I, "main", "Loading Minecraft 26.3 with Fabric Loader 0.18.1"),
            l("16:40:06", I, "Jello", "Jello 5.1 for 26.3 starting"),
            l("16:58:31", I, "Jello/Screenshots", "Saved screenshot 2026-12-12_16.58.31.png"),
            l("17:41:09", I, "Minecraft", "Stopping. Played for 1 h 1 min"),
        ],
    }
}

pub fn run_footer(run: usize, lines: usize, follow: bool) -> String {
    match run {
        0 => format!("{lines} lines · running for 4 min{}", if follow { " · following new lines" } else { "" }),
        1 => "Crashed after 13 s · crash report saved".into(),
        _ => "Closed normally after 1 h 1 min".into(),
    }
}
