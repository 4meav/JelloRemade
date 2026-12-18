//! In-memory token buckets. One process, so no shared store; counters start over on a restart.
//! IP addresses are only ever keys here, hashed with a per-run salt.

use std::collections::HashMap;
use std::sync::Mutex;
use std::time::{Duration, Instant};

use crate::error::{Error, Result};

/// `capacity` requests, refilled evenly over `per`.
#[derive(Clone, Copy, Debug)]
pub struct Rule {
    name: &'static str,
    capacity: f64,
    per: Duration,
}

const fn rule(name: &'static str, capacity: u32, per_secs: u64) -> Rule {
    Rule {
        name,
        capacity: capacity as f64,
        per: Duration::from_secs(per_secs),
    }
}

pub mod rules {
    use super::{Rule, rule};

    pub const AUTH_IP: Rule = rule("auth", 10, 60);
    pub const REST_IP: Rule = rule("ip", 300, 60);
    pub const REST_USER: Rule = rule("user", 60, 60);
    pub const FRIEND_REQUEST: Rule = rule("friend", 20, 86_400);
    pub const MESSAGE_PAIR: Rule = rule("message", 20, 60);
    pub const INVITE: Rule = rule("invite", 10, 60);
    pub const REPORT: Rule = rule("report", 10, 86_400);
    pub const EXPORT: Rule = rule("export", 5, 86_400);
    pub const SYNC_UPLOAD: Rule = rule("upload", 60, 3600);
    pub const BLOB_IP: Rule = rule("blob", 120, 60);
    pub const ADMIN_FAIL: Rule = rule("admin", 10, 600);
    /// Once per 5 s, with a small burst.
    pub const PRESENCE_SET: Rule = rule("presence", 3, 15);
    pub const PARTY_POS: Rule = rule("pos", 3, 3);
    /// New pings: 3 in 3 s and 20 a minute.
    pub const PING_BURST: Rule = rule("ping", 3, 3);
    pub const PING_MINUTE: Rule = rule("pingm", 20, 60);
    /// Updates (tap twice), take-backs and On my way, apart from new pings.
    pub const PING_UPDATE: Rule = rule("pingu", 10, 10);
    pub const EMOTE: Rule = rule("emote", 1, 3);
    pub const EMOTE_STOP: Rule = rule("emotestop", 1, 3);
    pub const WATCH: Rule = rule("watch", 2, 10);
}

struct Bucket {
    tokens: f64,
    last: Instant,
    rule: Rule,
}

impl Bucket {
    fn refill(&mut self, now: Instant) {
        let gained = now.duration_since(self.last).as_secs_f64() / self.rule.per.as_secs_f64() * self.rule.capacity;
        self.tokens = (self.tokens + gained).min(self.rule.capacity);
        self.last = now;
    }
}

#[derive(Default)]
pub struct Limiter {
    buckets: Mutex<HashMap<(&'static str, String), Bucket>>,
}

impl Limiter {
    pub fn check(&self, rule: Rule, key: impl ToString) -> Result<()> {
        let now = Instant::now();
        let mut buckets = self.buckets.lock().unwrap();
        let bucket = buckets.entry((rule.name, key.to_string())).or_insert(Bucket {
            tokens: rule.capacity,
            last: now,
            rule,
        });
        bucket.refill(now);
        if bucket.tokens >= 1.0 {
            bucket.tokens -= 1.0;
            Ok(())
        } else {
            let wait = (1.0 - bucket.tokens) / rule.capacity * rule.per.as_secs_f64();
            Err(Error::limited((wait * 1000.0).ceil() as u64))
        }
    }

    /// Whether the bucket is empty, without spending from it.
    pub fn exhausted(&self, rule: Rule, key: impl ToString) -> bool {
        let now = Instant::now();
        let mut buckets = self.buckets.lock().unwrap();
        match buckets.get_mut(&(rule.name, key.to_string())) {
            Some(b) => {
                b.refill(now);
                b.tokens < 1.0
            }
            None => false,
        }
    }

    /// Forgets buckets that are full again.
    pub fn prune(&self) {
        let now = Instant::now();
        self.buckets
            .lock()
            .unwrap()
            .retain(|_, b| now.duration_since(b.last) < b.rule.per);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn allowed(limiter: &Limiter, rule: Rule, key: &str, times: usize) -> usize {
        (0..times).filter(|_| limiter.check(rule, key).is_ok()).count()
    }

    #[test]
    fn new_pings_come_three_at_a_time() {
        let limiter = Limiter::default();
        assert_eq!(allowed(&limiter, rules::PING_BURST, "a", 5), 3);
        let wait = limiter.check(rules::PING_BURST, "a").unwrap_err().retry_after_ms.unwrap();
        assert!((900..=1_000).contains(&wait), "about a second for the next one, not {wait} ms");
        assert_eq!(allowed(&limiter, rules::PING_BURST, "b", 5), 3, "per player");
    }

    #[test]
    fn twenty_new_pings_a_minute() {
        let limiter = Limiter::default();
        assert_eq!(allowed(&limiter, rules::PING_MINUTE, "a", 25), 20);
    }

    #[test]
    fn updates_and_take_backs_have_their_own_bucket() {
        let limiter = Limiter::default();
        assert_eq!(allowed(&limiter, rules::PING_BURST, "a", 3), 3);
        assert_eq!(allowed(&limiter, rules::PING_UPDATE, "a", 12), 10);
    }
}
