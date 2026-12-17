//! Windows: embeds the Jello Launcher icon (`assets/icon/jello-launcher.ico`, resource id 1) in the exe, so
//! Explorer, shortcuts, the taskbar and Alt+Tab show it, with the exe's full details (who makes it, its version)
//! and an application manifest. Antivirus guesses about unsigned exes weigh both: an exe with no maker and no
//! manifest looks more like a dropped file than an app.
const MANIFEST: &str = r#"<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<assembly xmlns="urn:schemas-microsoft-com:asm.v1" manifestVersion="1.0">
  <trustInfo xmlns="urn:schemas-microsoft-com:asm.v3">
    <security>
      <requestedPrivileges>
        <requestedExecutionLevel level="asInvoker" uiAccess="false"/>
      </requestedPrivileges>
    </security>
  </trustInfo>
  <compatibility xmlns="urn:schemas-microsoft-com:compatibility.v1">
    <application>
      <!-- Windows 10 and 11 -->
      <supportedOS Id="{8e0f7a12-bfb3-4fe8-b9a5-48fd50a15a9a}"/>
    </application>
  </compatibility>
</assembly>
"#;

fn main() {
    println!("cargo:rerun-if-changed=assets/icon/jello-launcher.ico");
    println!("cargo:rerun-if-changed=build.rs");
    println!("cargo:rerun-if-env-changed=JELLO_VERSION");
    #[cfg(windows)]
    if std::env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("windows") {
        let mut res = winresource::WindowsResource::new();
        // the id src/assets.rs loads the window icon from (ICON_RESOURCE)
        res.set_icon_with_id("assets/icon/jello-launcher.ico", "1");
        // Task Manager and the "Open with" lists show FileDescription as the app's name
        res.set("FileDescription", "Jello Launcher");
        res.set("ProductName", "Jello Launcher");
        res.set("CompanyName", "Meav Prod");
        res.set("LegalCopyright", "\u{a9} 2026 Meav Prod");
        res.set("OriginalFilename", "Jello.exe");
        res.set("InternalName", "jello-launcher");
        // the release's own version ("6.0.0-beta.2"); FileVersion stays the crate's numeric one
        let version = std::env::var("JELLO_VERSION").ok().filter(|v| !v.is_empty()).unwrap_or_else(|| std::env::var("CARGO_PKG_VERSION").unwrap_or_default());
        res.set("ProductVersion", &version);
        res.set_manifest(MANIFEST);
        res.compile().expect("embed the launcher icon, details and manifest (needs the Windows SDK's rc.exe)");
    }
}
