//! Small OS-specific helpers: clipboard, rounded window corners, process start time.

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

#[cfg(not(windows))]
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

pub use imp::*;
