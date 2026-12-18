//! Per-feature kill switches.

use std::collections::HashSet;
use std::sync::RwLock;

use jello_network_proto::error::ErrorCode;
use jello_network_proto::ws::Features;

use crate::error::{Error, Result};

#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub enum Feature {
    Signups,
    Messages,
    Parties,
    Sync,
    Cosmetics,
    Waypoints,
    Positions,
    /// Look and ping. A ping also needs `Positions`.
    Pings,
}

impl Feature {
    pub const ALL: [Feature; 8] = [
        Feature::Signups,
        Feature::Messages,
        Feature::Parties,
        Feature::Sync,
        Feature::Cosmetics,
        Feature::Waypoints,
        Feature::Positions,
        Feature::Pings,
    ];

    pub fn as_str(self) -> &'static str {
        match self {
            Feature::Signups => "signups",
            Feature::Messages => "messages",
            Feature::Parties => "parties",
            Feature::Sync => "sync",
            Feature::Cosmetics => "cosmetics",
            Feature::Waypoints => "waypoints",
            Feature::Positions => "positions",
            Feature::Pings => "pings",
        }
    }

    pub fn parse(s: &str) -> Option<Feature> {
        Feature::ALL.into_iter().find(|f| f.as_str() == s)
    }
}

#[derive(Default)]
pub struct Flags {
    disabled: RwLock<HashSet<Feature>>,
}

impl Flags {
    pub fn set(&self, feature: Feature, enabled: bool) {
        let mut disabled = self.disabled.write().unwrap();
        if enabled {
            disabled.remove(&feature);
        } else {
            disabled.insert(feature);
        }
    }

    pub fn enabled(&self, feature: Feature) -> bool {
        !self.disabled.read().unwrap().contains(&feature)
    }

    pub fn require(&self, feature: Feature) -> Result<()> {
        if self.enabled(feature) {
            Ok(())
        } else {
            Err(Error::new(ErrorCode::FeatureDisabled))
        }
    }

    pub fn snapshot(&self) -> Features {
        Features {
            signups: self.enabled(Feature::Signups),
            messages: self.enabled(Feature::Messages),
            parties: self.enabled(Feature::Parties),
            sync: self.enabled(Feature::Sync),
            cosmetics: self.enabled(Feature::Cosmetics),
            waypoints: self.enabled(Feature::Waypoints),
            positions: self.enabled(Feature::Positions),
            pings: self.enabled(Feature::Pings),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn pings_have_their_own_switch() {
        assert_eq!(Feature::parse("pings"), Some(Feature::Pings));
        assert_eq!(Feature::Pings.as_str(), "pings");
        let flags = Flags::default();
        assert!(flags.snapshot().pings);
        flags.set(Feature::Pings, false);
        assert!(flags.require(Feature::Pings).is_err());
        assert!(flags.require(Feature::Positions).is_ok(), "positions stay on");
        let snapshot = flags.snapshot();
        assert!(!snapshot.pings && snapshot.positions);
        flags.set(Feature::Pings, true);
        assert!(flags.require(Feature::Pings).is_ok());
    }

    #[test]
    fn every_switch_parses_back() {
        for feature in Feature::ALL {
            assert_eq!(Feature::parse(feature.as_str()), Some(feature));
        }
        assert_eq!(Feature::parse("ping"), None);
    }
}
