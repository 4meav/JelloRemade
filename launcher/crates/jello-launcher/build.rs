//! Windows: embeds the Jello Launcher icon (`assets/icon/jello-launcher.ico`, resource id 1) in the exe, so
//! Explorer, shortcuts, the taskbar and Alt+Tab show it.
fn main() {
    println!("cargo:rerun-if-changed=assets/icon/jello-launcher.ico");
    println!("cargo:rerun-if-changed=build.rs");
    #[cfg(windows)]
    if std::env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("windows") {
        let mut res = winresource::WindowsResource::new();
        // the id src/assets.rs loads the window icon from (ICON_RESOURCE)
        res.set_icon_with_id("assets/icon/jello-launcher.ico", "1");
        // Task Manager and the "Open with" lists show FileDescription as the app's name
        res.set("FileDescription", "Jello Launcher");
        res.set("ProductName", "Jello Launcher");
        res.compile().expect("embed the launcher icon (needs the Windows SDK's rc.exe)");
    }
}
