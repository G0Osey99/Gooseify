//! The player's settings: defaults, validation and clamping.

use serde::{Deserialize, Serialize};
use serde_json::Value;

use crate::error::{AppError, Result};
use crate::fsx;
use crate::paths::Paths;

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum AfterLaunch {
    Keep,
    Hide,
    Quit,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum ReleaseChannel {
    Stable,
    Beta,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase", default)]
pub struct Settings {
    pub memory_mb: u32,
    pub width: u32,
    pub height: u32,
    pub fullscreen: bool,
    pub jvm_args: String,
    pub after_launch: AfterLaunch,
    pub auto_update: bool,
    pub channel: ReleaseChannel,
    pub reduce_motion: bool,
    pub onboarded: bool,
}

const MIN_MEMORY: u32 = 1024;
const MAX_JVM_ARGS: usize = 4096;

impl Default for Settings {
    fn default() -> Self {
        Self::defaults(total_memory_mb())
    }
}

pub fn total_memory_mb() -> u32 {
    let mut system = sysinfo::System::new();
    system.refresh_memory();
    u32::try_from(system.total_memory() / (1024 * 1024)).unwrap_or(u32::MAX)
}

impl Settings {
    pub fn defaults(total_mb: u32) -> Self {
        Self {
            memory_mb: (total_mb / 3).clamp(MIN_MEMORY, 4096),
            width: 1280,
            height: 720,
            fullscreen: false,
            jvm_args: String::new(),
            after_launch: AfterLaunch::Keep,
            auto_update: true,
            // Someone who installed a beta expects the next one.
            channel: if env!("CARGO_PKG_VERSION").contains('-') {
                ReleaseChannel::Beta
            } else {
                ReleaseChannel::Stable
            },
            reduce_motion: false,
            onboarded: false,
        }
    }

    pub fn clamped(mut self, total_mb: u32) -> Self {
        let most = (total_mb / 4 * 3).clamp(MIN_MEMORY, 32 * 1024);
        self.memory_mb = self.memory_mb.clamp(MIN_MEMORY, most);
        self.width = self.width.clamp(640, 7680);
        self.height = self.height.clamp(480, 4320);
        if self.jvm_args.len() > MAX_JVM_ARGS {
            let cut = (0..=MAX_JVM_ARGS)
                .rev()
                .find(|&i| self.jvm_args.is_char_boundary(i));
            self.jvm_args.truncate(cut.unwrap_or(0));
        }
        self
    }

    /// Applies the keys present in `patch`. Unknown keys and wrong types are refused.
    pub fn patched(&self, patch: &Value, total_mb: u32) -> Result<Self> {
        let invalid = |what: String| {
            AppError::unknown(
                "That setting isn't valid",
                format!("{what}. Change it back"),
            )
        };
        let mut merged = serde_json::to_value(self)?;
        let (Some(target), Some(changes)) = (merged.as_object_mut(), patch.as_object()) else {
            return Err(invalid(
                "Settings must be a list of names and values".into(),
            ));
        };
        for (key, value) in changes {
            if !target.contains_key(key) {
                return Err(invalid(format!("There is no setting called {key}")));
            }
            target.insert(key.clone(), value.clone());
        }
        let next: Self = serde_json::from_value(merged).map_err(|e| invalid(e.to_string()))?;
        Ok(next.clamped(total_mb))
    }

    pub fn load(paths: &Paths) -> Self {
        fsx::read_json_or_default::<Self>(&paths.settings()).clamped(total_memory_mb())
    }

    pub fn save(&self, paths: &Paths) -> Result<()> {
        fsx::write_json(&paths.settings(), self)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn default_memory_is_a_third_capped_at_four_gigabytes() {
        assert_eq!(Settings::defaults(36_864).memory_mb, 4096);
        assert_eq!(Settings::defaults(8192).memory_mb, 2730);
        assert_eq!(Settings::defaults(2048).memory_mb, MIN_MEMORY);
    }

    #[test]
    fn a_patch_is_clamped_to_the_machine() {
        let next = Settings::defaults(8192)
            .patched(
                &json!({"memoryMb": 999_999, "width": 1, "afterLaunch": "quit"}),
                8192,
            )
            .unwrap();
        assert_eq!((next.memory_mb, next.width), (6144, 640));
        assert_eq!(next.after_launch, AfterLaunch::Quit);
    }

    #[test]
    fn unknown_keys_and_wrong_types_are_refused() {
        let base = Settings::defaults(8192);
        assert!(base.patched(&json!({"nope": 1}), 8192).is_err());
        assert!(base.patched(&json!({"width": "wide"}), 8192).is_err());
        assert!(base.patched(&json!({"memoryMb": -5}), 8192).is_err());
    }
}
