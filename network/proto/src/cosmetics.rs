use std::collections::HashMap;

use serde::{Deserialize, Serialize};
use uuid::Uuid;

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Visibility {
    #[default]
    Everyone,
    Friends,
    Nobody,
}

impl Visibility {
    pub fn as_str(self) -> &'static str {
        match self {
            Visibility::Everyone => "everyone",
            Visibility::Friends => "friends",
            Visibility::Nobody => "nobody",
        }
    }

    pub fn parse(s: &str) -> Visibility {
        match s {
            "everyone" => Visibility::Everyone,
            "friends" => Visibility::Friends,
            _ => Visibility::Nobody,
        }
    }
}

#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct Loadout {
    #[serde(default)]
    pub cape: Option<String>,
    #[serde(default)]
    pub wings: Option<String>,
    #[serde(default)]
    pub hat: Option<String>,
    #[serde(default)]
    pub halo: Option<String>,
    #[serde(default)]
    pub pet: Option<String>,
    #[serde(default)]
    pub emotes: Vec<String>,
}

/// What other players get: a loadout without the emote list.
#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct PublicLoadout {
    pub cape: Option<String>,
    pub wings: Option<String>,
    pub hat: Option<String>,
    pub halo: Option<String>,
    pub pet: Option<String>,
}

impl From<&Loadout> for PublicLoadout {
    fn from(l: &Loadout) -> Self {
        PublicLoadout {
            cape: l.cape.clone(),
            wings: l.wings.clone(),
            hat: l.hat.clone(),
            halo: l.halo.clone(),
            pet: l.pet.clone(),
        }
    }
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct CosmeticsMe {
    pub loadout: Loadout,
    pub visible_to: Visibility,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct CosmeticsPut {
    pub loadout: Loadout,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub visible_to: Option<Visibility>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct CosmeticsBatch {
    /// Only the players whose cosmetics you may see.
    pub players: HashMap<Uuid, PublicLoadout>,
}
