//! Small OS-specific helpers: clipboard, rounded window corners, local time offset, process start time.

#[cfg(windows)]
mod imp {
    use std::ffi::c_void;
    use windows_sys::Win32::Foundation::{FILETIME, HWND};
    use windows_sys::Win32::Graphics::Dwm::DwmSetWindowAttribute;
    use windows_sys::Win32::System::DataExchange::{CloseClipboard, EmptyClipboard, GetClipboardData, OpenClipboard, SetClipboardData};
    use windows_sys::Win32::System::Memory::{GMEM_MOVEABLE, GlobalAlloc, GlobalLock, GlobalUnlock};
    use windows_sys::Win32::System::Ole::{CF_DIB, CF_HDROP, CF_UNICODETEXT};
    use windows_sys::Win32::System::SystemInformation::{GetLocalTime, GetSystemTime, GetSystemTimeAsFileTime};
    use windows_sys::Win32::System::Threading::{GetCurrentProcess, GetProcessTimes};

    /// Let a GUI-subsystem build print to the console it was started from.
    pub fn attach_parent_console() {
        unsafe {
            windows_sys::Win32::System::Console::AttachConsole(u32::MAX);
        }
    }

    pub fn clipboard_get() -> Option<String> {
        unsafe {
            if OpenClipboard(std::ptr::null_mut()) == 0 {
                return None;
            }
            let mut out = None;
            let h = GetClipboardData(CF_UNICODETEXT as u32);
            if !h.is_null() {
                let p = GlobalLock(h) as *const u16;
                if !p.is_null() {
                    let mut n = 0;
                    while *p.add(n) != 0 {
                        n += 1;
                    }
                    out = Some(String::from_utf16_lossy(std::slice::from_raw_parts(p, n)));
                    GlobalUnlock(h);
                }
            }
            CloseClipboard();
            out
        }
    }

    pub fn clipboard_set(s: &str) {
        let wide: Vec<u16> = s.encode_utf16().chain(std::iter::once(0)).collect();
        unsafe {
            if OpenClipboard(std::ptr::null_mut()) == 0 {
                return;
            }
            EmptyClipboard();
            let h = GlobalAlloc(GMEM_MOVEABLE, wide.len() * 2);
            if !h.is_null() {
                let p = GlobalLock(h) as *mut u16;
                if !p.is_null() {
                    std::ptr::copy_nonoverlapping(wide.as_ptr(), p, wide.len());
                    GlobalUnlock(h);
                    SetClipboardData(CF_UNICODETEXT as u32, h);
                }
            }
            CloseClipboard();
        }
    }

    /// Put a file on the clipboard, as Explorer's Copy does, so it can be pasted into a folder or a chat.
    pub fn clipboard_set_file(path: &std::path::Path) -> bool {
        // DROPFILES: the list starts at byte 20, the drop point and "non-client" flag are zero, the names are wide
        let mut drop = Vec::new();
        for v in [20u32, 0, 0, 0, 1] {
            drop.extend_from_slice(&v.to_le_bytes());
        }
        for c in path.to_string_lossy().replace('/', "\\").encode_utf16().chain([0, 0]) {
            drop.extend_from_slice(&c.to_le_bytes());
        }
        unsafe {
            if OpenClipboard(std::ptr::null_mut()) == 0 {
                return false;
            }
            EmptyClipboard();
            let mut ok = false;
            let hmem = GlobalAlloc(GMEM_MOVEABLE, drop.len());
            if !hmem.is_null() {
                let p = GlobalLock(hmem) as *mut u8;
                if !p.is_null() {
                    std::ptr::copy_nonoverlapping(drop.as_ptr(), p, drop.len());
                    GlobalUnlock(hmem);
                    ok = !SetClipboardData(CF_HDROP as u32, hmem).is_null();
                }
            }
            CloseClipboard();
            ok
        }
    }

    /// Put an image on the clipboard as a device-independent bitmap (what Paint, Discord and Word paste).
    /// `rgba` is `w * h * 4` bytes, top row first. Alpha is dropped (screenshots are opaque).
    pub fn clipboard_set_image(rgba: &[u8], w: u32, h: u32) -> bool {
        let (wu, hu) = (w as usize, h as usize);
        if w == 0 || h == 0 || rgba.len() < wu * hu * 4 {
            return false;
        }
        let mut dib = Vec::with_capacity(40 + wu * hu * 4);
        for v in [40u32, w, h] {
            dib.extend_from_slice(&v.to_le_bytes()); // biSize, biWidth, biHeight (positive = bottom-up)
        }
        dib.extend_from_slice(&1u16.to_le_bytes()); // planes
        dib.extend_from_slice(&32u16.to_le_bytes()); // bit count
        dib.extend_from_slice(&0u32.to_le_bytes()); // BI_RGB
        dib.extend_from_slice(&((wu * hu * 4) as u32).to_le_bytes());
        dib.extend_from_slice(&[0u8; 16]); // pixels per metre x/y, colours used / important
        for y in (0..hu).rev() {
            for px in rgba[y * wu * 4..(y + 1) * wu * 4].as_chunks::<4>().0 {
                dib.extend_from_slice(&[px[2], px[1], px[0], 255]);
            }
        }
        unsafe {
            if OpenClipboard(std::ptr::null_mut()) == 0 {
                return false;
            }
            EmptyClipboard();
            let mut ok = false;
            let hmem = GlobalAlloc(GMEM_MOVEABLE, dib.len());
            if !hmem.is_null() {
                let p = GlobalLock(hmem) as *mut u8;
                if !p.is_null() {
                    std::ptr::copy_nonoverlapping(dib.as_ptr(), p, dib.len());
                    GlobalUnlock(hmem);
                    ok = !SetClipboardData(CF_DIB as u32, hmem).is_null();
                }
            }
            CloseClipboard();
            ok
        }
    }

    /// Ask DWM for rounded window corners (Windows 11; ignored elsewhere).
    pub fn round_corners(hwnd: isize) {
        const DWMWA_WINDOW_CORNER_PREFERENCE: u32 = 33;
        const DWMWCP_ROUND: u32 = 2;
        let pref = DWMWCP_ROUND;
        unsafe {
            DwmSetWindowAttribute(hwnd as HWND, DWMWA_WINDOW_CORNER_PREFERENCE, &pref as *const u32 as *const c_void, 4);
        }
    }

    /// Local time minus UTC, in seconds, right now (so DST is as of today).
    pub fn local_utc_offset_secs() -> i64 {
        unsafe {
            let (mut l, mut u) = (std::mem::zeroed(), std::mem::zeroed());
            GetLocalTime(&mut l);
            GetSystemTime(&mut u);
            let secs = |t: &windows_sys::Win32::Foundation::SYSTEMTIME| t.wHour as i64 * 3600 + t.wMinute as i64 * 60 + t.wSecond as i64;
            let mut d = secs(&l) - secs(&u);
            // the two clocks can be on different calendar days
            if d > 12 * 3600 {
                d -= 86400;
            } else if d < -12 * 3600 {
                d += 86400;
            }
            d
        }
    }

    /// Milliseconds since this process was created.
    pub fn since_process_start_ms() -> Option<f64> {
        unsafe {
            let z = FILETIME { dwLowDateTime: 0, dwHighDateTime: 0 };
            let (mut c, mut e, mut k, mut u) = (z, z, z, z);
            if GetProcessTimes(GetCurrentProcess(), &mut c, &mut e, &mut k, &mut u) == 0 {
                return None;
            }
            let mut now = z;
            GetSystemTimeAsFileTime(&mut now);
            let t = |f: FILETIME| ((f.dwHighDateTime as u64) << 32 | f.dwLowDateTime as u64) as f64;
            Some((t(now) - t(c)) / 10_000.0)
        }
    }
}

/// Mac and Linux: the clipboard through `arboard` (Mac pasteboard, X11, and Wayland through XWayland), the time
/// zone through `localtime_r`. File copy (Finder's or Nautilus' "Copy") is not offered here.
#[cfg(unix)]
mod imp {
    use std::cell::RefCell;

    pub fn attach_parent_console() {}

    thread_local! {
        // One clipboard for the life of the UI thread: on X11 the copied text is served by this process, so the
        // object has to outlive the copy (arboard hands it to a clipboard manager when it is dropped).
        static CLIP: RefCell<Option<arboard::Clipboard>> = const { RefCell::new(None) };
    }

    fn with_clip<T>(f: impl FnOnce(&mut arboard::Clipboard) -> Option<T>) -> Option<T> {
        CLIP.with(|c| {
            let mut c = c.borrow_mut();
            if c.is_none() {
                *c = arboard::Clipboard::new().map_err(|e| eprintln!("clipboard: {e}")).ok();
            }
            f(c.as_mut()?)
        })
    }

    pub fn clipboard_get() -> Option<String> {
        with_clip(|c| c.get_text().ok())
    }

    pub fn clipboard_set(s: &str) {
        with_clip(|c| c.set_text(s).map_err(|e| eprintln!("clipboard: {e}")).ok());
    }

    /// `rgba` is `w * h * 4` bytes, top row first.
    pub fn clipboard_set_image(rgba: &[u8], w: u32, h: u32) -> bool {
        let (wu, hu) = (w as usize, h as usize);
        if w == 0 || h == 0 || rgba.len() < wu * hu * 4 {
            return false;
        }
        let img = arboard::ImageData { width: wu, height: hu, bytes: std::borrow::Cow::Borrowed(&rgba[..wu * hu * 4]) };
        with_clip(|c| c.set_image(img).map_err(|e| eprintln!("clipboard: {e}")).ok()).is_some()
    }

    pub fn clipboard_set_file(_path: &std::path::Path) -> bool {
        false
    }

    pub fn round_corners(_hwnd: isize) {}

    /// Local time minus UTC, in seconds, right now (so DST is as of today).
    pub fn local_utc_offset_secs() -> i64 {
        // SAFETY: time(NULL) and localtime_r with a zeroed tm that the call fills; no pointers are kept.
        unsafe {
            let now: libc::time_t = libc::time(std::ptr::null_mut());
            let mut tm: libc::tm = std::mem::zeroed();
            if libc::localtime_r(&now, &mut tm).is_null() {
                return 0;
            }
            tm.tm_gmtoff as i64
        }
    }

    /// Milliseconds since this process was created.
    #[cfg(target_os = "linux")]
    pub fn since_process_start_ms() -> Option<f64> {
        // /proc/self/stat field 22 is the start time in clock ticks after boot; /proc/uptime is seconds after boot
        let stat = std::fs::read_to_string("/proc/self/stat").ok()?;
        let start_ticks: f64 = super::proc_start_ticks(&stat)?;
        let uptime: f64 = std::fs::read_to_string("/proc/uptime").ok()?.split_whitespace().next()?.parse().ok()?;
        // SAFETY: sysconf has no preconditions.
        let hz = unsafe { libc::sysconf(libc::_SC_CLK_TCK) };
        (hz > 0).then(|| (uptime - start_ticks / hz as f64) * 1000.0)
    }

    /// Milliseconds since this process was created.
    #[cfg(target_os = "macos")]
    pub fn since_process_start_ms() -> Option<f64> {
        // SAFETY: proc_pidinfo writes at most `size` bytes into the zeroed struct we own.
        unsafe {
            let mut info: libc::proc_bsdinfo = std::mem::zeroed();
            let size = std::mem::size_of::<libc::proc_bsdinfo>() as libc::c_int;
            let n = libc::proc_pidinfo(libc::getpid(), libc::PROC_PIDTBSDINFO, 0, &mut info as *mut _ as *mut libc::c_void, size);
            if n != size {
                return None;
            }
            let start = info.pbi_start_tvsec as f64 * 1000.0 + info.pbi_start_tvusec as f64 / 1000.0;
            let now = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).ok()?.as_secs_f64() * 1000.0;
            Some(now - start)
        }
    }

    #[cfg(not(any(target_os = "linux", target_os = "macos")))]
    pub fn since_process_start_ms() -> Option<f64> {
        None
    }
}

/// Anything else (no window system the launcher supports): no clipboard, UTC.
#[cfg(not(any(windows, unix)))]
mod imp {
    pub fn attach_parent_console() {}
    pub fn clipboard_get() -> Option<String> {
        None
    }
    pub fn clipboard_set(_s: &str) {}
    pub fn clipboard_set_image(_rgba: &[u8], _w: u32, _h: u32) -> bool {
        false
    }
    pub fn clipboard_set_file(_path: &std::path::Path) -> bool {
        false
    }
    pub fn round_corners(_hwnd: isize) {}
    pub fn since_process_start_ms() -> Option<f64> {
        None
    }
    pub fn local_utc_offset_secs() -> i64 {
        0
    }
}

/// Field 22 of `/proc/<pid>/stat` (start time in clock ticks). The command name in field 2 is in parentheses and
/// may hold spaces, so counting starts after its closing parenthesis.
#[cfg_attr(not(target_os = "linux"), allow(dead_code))]
fn proc_start_ticks(stat: &str) -> Option<f64> {
    let rest = &stat[stat.rfind(')')? + 1..];
    // after ")" come field 3 (state) onward, so field 22 is the 20th
    rest.split_whitespace().nth(19)?.parse().ok()
}

pub use imp::*;

#[cfg(test)]
mod tests {
    #[test]
    fn proc_stat_start_time() {
        // a command name with spaces and a parenthesis, as Linux allows
        let stat = "4242 (jello launcher) (x)) S 1 4242 4242 0 -1 4194560 1234 0 0 0 10 5 0 0 20 0 9 0 987654 123456789 4000";
        assert_eq!(super::proc_start_ticks(stat), Some(987654.0));
        assert_eq!(super::proc_start_ticks("garbage"), None);
    }

    #[test]
    fn local_offset_is_a_real_zone() {
        // every zone on Earth is within -12 h .. +14 h of UTC, in whole quarter hours (Windows reads two clocks one
        // after the other, so it may be a second out)
        let off = super::local_utc_offset_secs();
        assert!((-12 * 3600 - 2..=14 * 3600 + 2).contains(&off), "{off}");
        let r = off.rem_euclid(900);
        assert!(r <= 2 || r >= 898, "{off}");
    }
}
