//! Small local-time helpers for run labels (no date/time crate): unix ms -> "Today 21:14". The words and the
//! order of day and month come from the language files (`time.*`).
use jello_core::t;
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

/// "Dec", "Dez.", "12月".
fn month_short(m: u32) -> &'static str {
    match m {
        1 => t!("time.month_short.1"),
        2 => t!("time.month_short.2"),
        3 => t!("time.month_short.3"),
        4 => t!("time.month_short.4"),
        5 => t!("time.month_short.5"),
        6 => t!("time.month_short.6"),
        7 => t!("time.month_short.7"),
        8 => t!("time.month_short.8"),
        9 => t!("time.month_short.9"),
        10 => t!("time.month_short.10"),
        11 => t!("time.month_short.11"),
        _ => t!("time.month_short.12"),
    }
}

/// "October", "Oktober", "10月" (on its own, as in "October 2026").
fn month_name(m: u32) -> &'static str {
    match m {
        1 => t!("time.month.1"),
        2 => t!("time.month.2"),
        3 => t!("time.month.3"),
        4 => t!("time.month.4"),
        5 => t!("time.month.5"),
        6 => t!("time.month.6"),
        7 => t!("time.month.7"),
        8 => t!("time.month.8"),
        9 => t!("time.month.9"),
        10 => t!("time.month.10"),
        11 => t!("time.month.11"),
        _ => t!("time.month.12"),
    }
}

/// "Dec 11", "11. Dez.", "12月11日".
fn short_date(m: u32, d: u32) -> String {
    t!("time.date", month = month_short(m), day = d)
}

/// "Dec 17, 2026" (the language's order).
pub fn date_year(m: u32, d: u32, y: i64) -> String {
    t!("time.date_year", month = month_short(m), day = d, year = y)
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
        0 => t!("time.today_at", time = hm),
        1 => t!("time.yesterday_at", time = hm),
        _ => t!("time.date_at", date = short_date(m, d), time = hm),
    }
}

/// "just now", "2 min ago", "3 h ago", "yesterday", "12 days ago".
pub fn ago(then_ms: i64, now: i64) -> String {
    let s = (now - then_ms).max(0) / 1000;
    match s {
        0..60 => t!("time.ago.now").into(),
        60..3600 => t!("time.ago.min", n = s / 60),
        3600..86400 => t!("time.ago.h", n = s / 3600),
        86400..172_800 => t!("time.ago.yesterday").into(),
        _ => t!("time.ago.days", count = s / 86400),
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
    let (y, m, ..) = parts(ms);
    t!("time.month_year", month = month_name(m), year = y)
}

/// "13 s", "4 min", "1 h 1 min".
pub fn duration(ms: i64) -> String {
    let s = (ms / 1000).max(0);
    if s < 60 {
        t!("time.duration.s", n = s)
    } else if s < 3600 {
        t!("time.duration.min", n = s / 60)
    } else {
        t!("time.duration.h_min", h = s / 3600, min = s % 3600 / 60)
    }
}

/// Days since 1970-01-01 of a calendar date (days-from-civil, Howard Hinnant).
fn civil_days(y: i64, m: u32, d: u32) -> i64 {
    let y = if m <= 2 { y - 1 } else { y };
    let era = y.div_euclid(400);
    let yoe = y - era * 400;
    let mp = (m as i64 + 9) % 12;
    let doy = (153 * mp + 2) / 5 + d as i64 - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    era * 146_097 + doe - 719_468
}

/// A day the Jello data names (`"2026-12-20"`): "Today", "Yesterday", "Dec 20" (with the year when it is not this
/// one). `None` for anything that isn't such a date.
pub fn date_label(iso: &str, now: i64) -> Option<String> {
    let mut it = iso.trim().splitn(3, '-');
    let y: i64 = it.next()?.parse().ok()?;
    let m: u32 = it.next()?.parse().ok()?;
    let d: u32 = it.next()?.parse().ok()?;
    if !(1..=12).contains(&m) || !(1..=31).contains(&d) {
        return None;
    }
    let (ny, nm, nd, ..) = parts(now);
    Some(match civil_days(ny, nm, nd) - civil_days(y, m, d) {
        0 => t!("time.today").into(),
        1 => t!("time.yesterday").into(),
        _ if y == ny => short_date(m, d),
        _ => date_year(m, d, y),
    })
}

/// "Updated today", "Updated yesterday", "Updated Dec 20": when a part of the Jello data last changed.
pub fn updated_label(iso: &str, now: i64) -> Option<String> {
    let label = date_label(iso, now)?;
    Some(if label == t!("time.today") {
        t!("data.updated.today").into()
    } else if label == t!("time.yesterday") {
        t!("data.updated.yesterday").into()
    } else {
        t!("data.updated.on", date = label)
    })
}

/// Section heading for a day: "TODAY", "YESTERDAY", "DECEMBER 11" (with the year when it is not this one).
pub fn day_heading(ms: i64, now: i64) -> String {
    let age = day_number(now) - day_number(ms);
    match age {
        i64::MIN..=0 => t!("time.today").to_uppercase(),
        1 => t!("time.yesterday").to_uppercase(),
        _ => {
            let (y, m, d, _, _) = parts(ms);
            let (ny, ..) = parts(now);
            let date = if y == ny { short_date(m, d) } else { date_year(m, d, y) };
            date.to_uppercase()
        }
    }
}
