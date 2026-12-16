use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::Millis;

/// The five switches of the Join screen.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Privacy {
    pub appear_offline: bool,
    pub show_server: bool,
    pub share_position: bool,
    pub show_cosmetics: bool,
    pub cloud_sync: bool,
}

impl Default for Privacy {
    fn default() -> Self {
        Privacy {
            appear_offline: false,
            show_server: true,
            share_position: true,
            show_cosmetics: true,
            cloud_sync: false,
        }
    }
}

#[derive(Clone, Copy, Debug, Default, Serialize, Deserialize)]
pub struct PrivacyPatch {
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub appear_offline: Option<bool>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub show_server: Option<bool>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub share_position: Option<bool>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub show_cosmetics: Option<bool>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub cloud_sync: Option<bool>,
}

impl PrivacyPatch {
    pub fn apply(&self, to: Privacy) -> Privacy {
        Privacy {
            appear_offline: self.appear_offline.unwrap_or(to.appear_offline),
            show_server: self.show_server.unwrap_or(to.show_server),
            share_position: self.share_position.unwrap_or(to.share_position),
            show_cosmetics: self.show_cosmetics.unwrap_or(to.show_cosmetics),
            cloud_sync: self.cloud_sync.unwrap_or(to.cloud_sync),
        }
    }
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Me {
    pub uuid: Uuid,
    pub name: String,
    pub created_at: Millis,
    pub privacy: Privacy,
    pub muted_until: Option<Millis>,
    pub banned: bool,
    pub warnings: u32,
}
