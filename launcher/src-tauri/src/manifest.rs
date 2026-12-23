//! `channel/client.json`: exactly what gets installed.

use std::collections::BTreeMap;

use serde::{Deserialize, Serialize};

use crate::error::{AppError, Result};
use crate::fsx::safe_relative;
use crate::platform::Platform;

/// The copy that ships inside the launcher.
pub const SHIPPED: &str = include_str!("../../../channel/client.json");

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Manifest {
    pub schema: u32,
    pub sequence: u64,
    pub minecraft: Minecraft,
    pub loader: Loader,
    pub excluded_libraries: Vec<String>,
    pub java: Java,
    pub mods: Vec<ModEntry>,
    #[serde(default)]
    pub seeds: Vec<Seed>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Minecraft {
    pub version: String,
    pub url: String,
    pub sha1: String,
    pub size: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Loader {
    pub version: String,
    pub main_class: String,
    pub jvm_args: Vec<String>,
    pub libraries: Vec<PinnedLibrary>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PinnedLibrary {
    pub name: String,
    pub path: String,
    pub url: String,
    /// Where else to get the same file. Beta 8 and older don't look at it.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub mirror: Option<String>,
    pub sha1: String,
    pub size: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Java {
    pub major: u32,
    pub platforms: BTreeMap<String, JavaBuild>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct JavaBuild {
    pub release: String,
    pub url: String,
    pub sha256: String,
    pub size: u64,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum ModKind {
    Gooseify,
    Performance,
    Library,
    User,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ModEntry {
    pub id: String,
    pub name: String,
    pub version: String,
    pub author: String,
    pub license: String,
    pub description: String,
    pub page: Option<String>,
    pub file: String,
    /// Missing only for our own mod before it has a release.
    pub url: Option<String>,
    pub sha512: Option<String>,
    pub size: u64,
    pub platforms: Vec<String>,
    pub required: bool,
    pub enabled_by_default: bool,
    pub kind: ModKind,
}

/// A settings file written once, when it doesn't exist.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Seed {
    pub path: String,
    pub text: String,
}

fn invalid(what: &str) -> AppError {
    AppError::download(format!(
        "The list of files is invalid ({what}). Report this to us"
    ))
}

impl Manifest {
    pub fn parse(data: &[u8]) -> Result<Self> {
        let manifest: Self = serde_json::from_slice(data).map_err(|e| invalid(&e.to_string()))?;
        manifest.validate()?;
        Ok(manifest)
    }

    fn validate(&self) -> Result<()> {
        if self.schema != 1 {
            return Err(invalid("made for a newer launcher"));
        }
        safe_relative(&self.minecraft.version)?;
        for library in &self.loader.libraries {
            safe_relative(&library.path)?;
        }
        for build in self.java.platforms.values() {
            safe_relative(&build.release)?;
        }
        for entry in &self.mods {
            safe_relative(&entry.file)?;
            if !entry.file.ends_with(".jar") || entry.url.is_some() != entry.sha512.is_some() {
                return Err(invalid(&entry.id));
            }
        }
        for seed in &self.seeds {
            if seed.path != "options.txt" && !safe_relative(&seed.path)?.starts_with("config") {
                return Err(invalid("a settings file outside config"));
            }
        }
        Ok(())
    }

    pub fn mods_for(&self, platform: Platform) -> impl Iterator<Item = &ModEntry> {
        self.mods
            .iter()
            .filter(move |m| m.platforms.iter().any(|p| p == platform.key()))
    }

    pub fn java_for(&self, platform: Platform) -> Result<&JavaBuild> {
        self.java
            .platforms
            .get(platform.key())
            .ok_or_else(|| invalid("no Java for this computer"))
    }

    /// Version of our mod in this channel.
    pub fn gooseify_version(&self) -> Option<String> {
        self.mods
            .iter()
            .find(|m| m.kind == ModKind::Gooseify)
            .map(|m| m.version.clone())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_shipped_manifest_is_valid_and_complete_for_every_platform() {
        let manifest = Manifest::parse(SHIPPED.as_bytes()).unwrap();
        for platform in [Platform::MacArm64, Platform::MacX64, Platform::WindowsX64] {
            manifest.java_for(platform).unwrap();
            let ids: Vec<_> = manifest.mods_for(platform).map(|m| m.id.as_str()).collect();
            for needed in ["gooseify", "pylon", "osl", "argentum"] {
                assert!(ids.contains(&needed), "{needed} on {}", platform.key());
            }
            assert_eq!(ids.contains(&"slipstream"), platform.is_mac());
            assert_eq!(
                ids.contains(&"windows-priority-boost"),
                platform == Platform::WindowsX64
            );
        }
    }

    #[test]
    fn log4j_is_new_enough_to_be_safe_from_cve_2021_44228() {
        let manifest = Manifest::parse(SHIPPED.as_bytes()).unwrap();
        let version = manifest
            .loader
            .libraries
            .iter()
            .find_map(|l| l.name.strip_prefix("org.apache.logging.log4j:log4j-core:"))
            .expect("the game's own log4j must be replaced");
        let mut parts = version.split('.').map(|p| p.parse::<u32>().unwrap());
        assert!(
            (parts.next(), parts.next()) >= (Some(2), Some(17)),
            "{version}"
        );
    }

    #[test]
    fn unsafe_paths_and_unhashed_downloads_are_refused() {
        let mut value: serde_json::Value = serde_json::from_str(SHIPPED).unwrap();
        value["mods"][1]["file"] = "../evil.jar".into();
        assert!(Manifest::parse(value.to_string().as_bytes()).is_err());
        let mut value: serde_json::Value = serde_json::from_str(SHIPPED).unwrap();
        value["mods"][1]["sha512"] = serde_json::Value::Null;
        assert!(Manifest::parse(value.to_string().as_bytes()).is_err());
        value = serde_json::from_str(SHIPPED).unwrap();
        value["seeds"][0]["path"] = "mods/x.jar".into();
        assert!(Manifest::parse(value.to_string().as_bytes()).is_err());
    }
}
