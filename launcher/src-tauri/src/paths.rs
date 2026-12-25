//! Where everything lives inside the data folder.

use std::path::{Path, PathBuf};

use crate::error::{AppError, Result};

#[derive(Debug, Clone)]
pub struct Paths {
    pub root: PathBuf,
}

impl Paths {
    pub fn new(root: PathBuf) -> Self {
        Self { root }
    }

    /// `GOOSEIFY_DATA` wins, so tests never touch the real folder.
    pub fn from_env() -> Result<Self> {
        if let Some(dir) = std::env::var_os("GOOSEIFY_DATA").filter(|v| !v.is_empty()) {
            return Ok(Self::new(PathBuf::from(dir)));
        }
        let base = dirs::data_dir().ok_or_else(|| {
            AppError::new(
                "disk",
                "No folder for app data was found",
                "Set the GOOSEIFY_DATA variable to a folder",
            )
        })?;
        Ok(Self::new(base.join("Gooseify")))
    }

    fn at(&self, relative: &str) -> PathBuf {
        relative
            .split('/')
            .fold(self.root.clone(), |path, part| path.join(part))
    }

    pub fn settings(&self) -> PathBuf {
        self.at("settings.json")
    }
    pub fn accounts(&self) -> PathBuf {
        self.at("accounts.json")
    }
    pub fn mod_state(&self) -> PathBuf {
        self.at("mods.json")
    }
    pub fn cache(&self) -> PathBuf {
        self.at("cache")
    }
    pub fn libraries(&self) -> PathBuf {
        self.at("libraries")
    }
    pub fn versions(&self) -> PathBuf {
        self.at("versions")
    }
    pub fn assets(&self) -> PathBuf {
        self.at("assets")
    }
    pub fn java(&self) -> PathBuf {
        self.at("java")
    }
    pub fn mod_store(&self) -> PathBuf {
        self.at("modstore")
    }
    pub fn natives(&self) -> PathBuf {
        self.at("natives")
    }
    pub fn game(&self) -> PathBuf {
        self.at("game")
    }
    pub fn mods(&self) -> PathBuf {
        self.at("game/mods")
    }
    pub fn packs(&self) -> PathBuf {
        self.at("game/resourcepacks")
    }
    pub fn skins(&self) -> PathBuf {
        self.at("skins")
    }
    pub fn origins(&self) -> PathBuf {
        self.at("modrinth.json")
    }
    pub fn logs(&self) -> PathBuf {
        self.at("logs")
    }
    pub fn backups(&self) -> PathBuf {
        self.at("backups")
    }
    pub fn root(&self) -> &Path {
        &self.root
    }
}
