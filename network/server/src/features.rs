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
}

impl Feature {
    pub const ALL: [Feature; 7] = [
        Feature::Signups,
        Feature::Messages,
        Feature::Parties,
        Feature::Sync,
        Feature::Cosmetics,
        Feature::Waypoints,
        Feature::Positions,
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
        }
    }
}
