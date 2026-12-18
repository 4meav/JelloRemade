//! Small local-time helpers for run labels (no date/time crate): unix ms -> "Today 21:14".
use jello_ui::platform;
use std::time::{SystemTime, UNIX_EPOCH};

pub fn now_ms() -> i64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_millis() as i64).unwrap_or(0)
}

/// (year, month 1-12, day, hour, minute) in local time.
fn parts(ms: i64) -> (i64, u32, u32, u32, u32) {
    let secs = ms.div_euclid(1000) + platform::local_utc_offset_secs();
    let days = secs.div_euclid(86400);
    let rem = secs.rem_euclid(86400);
    // civil-from-days (Howard Hinnant)
    let z = days + 719_468;
    let era = z.div_euclid(146_097);
    let doe = z.rem_euclid(146_097);
    let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = (doy - (153 * mp + 2) / 5 + 1) as u32;
    let m = if mp < 10 { mp + 3 } else { mp - 9 } as u32;
    let y = yoe + era * 400 + i64::from(m <= 2);
    (y, m, d, (rem / 3600) as u32, (rem % 3600 / 60) as u32)
}

/// Local calendar day number of a unix time in ms (for grouping and Today / Yesterday).
pub fn day_number(ms: i64) -> i64 {
    (ms.div_euclid(1000) + platform::local_utc_offset_secs()).div_euclid(86400)
}

/// "Today 21:14", "Yesterday 18:02", "Dec 11 16:40".
pub fn run_label(started_ms: i64, now: i64) -> String {
    let (_, m, d, hh, mm) = parts(started_ms);
    let age = day_number(now) - day_number(started_ms);
    let hm = format!("{hh:02}:{mm:02}");
    match age {
        0 => format!("Today {hm}"),
        1 => format!("Yesterday {hm}"),
        _ => {
            const MONTHS: [&str; 12] = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
            format!("{} {d} {hm}", MONTHS[(m - 1) as usize % 12])
        }
    }
}

/// "just now", "2 min ago", "3 h ago", "yesterday", "12 days ago".
pub fn ago(then_ms: i64, now: i64) -> String {
    let s = (now - then_ms).max(0) / 1000;
    match s {
        0..60 => "just now".into(),
        60..3600 => format!("{} min ago", s / 60),
        3600..86400 => format!("{} h ago", s / 3600),
        86400..172_800 => "yesterday".into(),
        _ => format!("{} days ago", s / 86400),
    }
}

/// The given local time of day, `days` days before `now` (mock data).
pub fn days_ago_at(now: i64, days: i64, hour: i64, minute: i64) -> i64 {
    let (_, _, _, h, m) = parts(now);
    now - (h as i64 * 60 + m as i64) * 60_000 - days * 86_400_000 + (hour * 60 + minute) * 60_000
}

/// "2 min ago" for the last hour, else [`run_label`]'s "Today 21:14".
pub fn recent_label(then_ms: i64, now: i64) -> String {
    let age = now - then_ms;
    if (0..3_600_000).contains(&age) { ago(then_ms, now) } else { run_label(then_ms, now) }
}

/// "21:14" in local time.
pub fn clock(ms: i64) -> String {
    let (_, _, _, h, m) = parts(ms);
    format!("{h:02}:{m:02}")
}

/// "2026-12-17": a date that sorts, for folder names.
pub fn iso_date(ms: i64) -> String {
    let (y, m, d, ..) = parts(ms);
    format!("{y:04}-{m:02}-{d:02}")
}

/// "2026-12-17T21:14:05" in local time, no zone: the freedesktop.org Trash's DeletionDate.
#[cfg_attr(not(all(unix, not(target_os = "macos"))), allow(dead_code))]
pub fn iso_local(ms: i64) -> String {
    let (y, mo, d, h, mi) = parts(ms);
    format!("{y:04}-{mo:02}-{d:02}T{h:02}:{mi:02}:{:02}", ms.div_euclid(1000).rem_euclid(60))
}

/// "October 2026".
pub fn month_year(ms: i64) -> String {
    const MONTHS: [&str; 12] = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];
    let (y, m, ..) = parts(ms);
    format!("{} {y}", MONTHS[(m - 1) as usize % 12])
}

/// "13 s", "4 min", "1 h 1 min".
pub fn duration(ms: i64) -> String {
    let s = (ms / 1000).max(0);
    if s < 60 {
        format!("{s} s")
    } else if s < 3600 {
        format!("{} min", s / 60)
    } else {
        format!("{} h {} min", s / 3600, s % 3600 / 60)
    }
}

/// Section heading for a day: "TODAY", "YESTERDAY", "DECEMBER 11" (with the year when it is not this one).
pub fn day_heading(ms: i64, now: i64) -> String {
    let age = day_number(now) - day_number(ms);
    match age {
        i64::MIN..=0 => "TODAY".into(),
        1 => "YESTERDAY".into(),
        _ => {
            const MONTHS: [&str; 12] = ["JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"];
            let (y, m, d, _, _) = parts(ms);
            let (ny, ..) = parts(now);
            if y == ny { format!("{} {d}", MONTHS[(m - 1) as usize % 12]) } else { format!("{} {d}, {y}", MONTHS[(m - 1) as usize % 12]) }
        }
    }
}
