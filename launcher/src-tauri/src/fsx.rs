//! Small file helpers: swap-in writes, JSON, and paths that can't leave their folder.

use std::io::Write;
use std::path::{Component, Path, PathBuf};

use serde::de::DeserializeOwned;
use serde::Serialize;

use crate::error::{AppError, Result};

/// Writes to a temporary file beside `path`, then swaps it in.
pub fn atomic_write(path: &Path, data: &[u8]) -> Result<()> {
    if let Some(parent) = path.parent() {
        std::fs::create_dir_all(parent)?;
    }
    let temp = temp_path(path);
    let mut file = std::fs::File::create(&temp)?;
    file.write_all(data)?;
    file.sync_all()?;
    std::fs::rename(&temp, path)?;
    Ok(())
}

pub fn temp_path(path: &Path) -> PathBuf {
    let mut name = path.as_os_str().to_owned();
    name.push(".part");
    PathBuf::from(name)
}

/// Copies beside `target`, then swaps it in.
pub fn copy(source: &Path, target: &Path) -> Result<()> {
    if let Some(parent) = target.parent() {
        std::fs::create_dir_all(parent)?;
    }
    let temp = temp_path(target);
    std::fs::copy(source, &temp)?;
    std::fs::rename(&temp, target)?;
    Ok(())
}

/// A file name every system accepts, from one that came from somewhere else.
pub fn plain_name(text: &str) -> String {
    let swap = |c: char| match c {
        '<' | '>' | ':' | '"' | '/' | '\\' | '|' | '?' | '*' => '_',
        c if c.is_control() => '_',
        c => c,
    };
    let name: String = text.chars().map(swap).collect();
    let name = name.trim().trim_start_matches('.').trim_end_matches('.');
    if name.is_empty() {
        return "file".into();
    }
    name.to_owned()
}

pub fn write_json<T: Serialize>(path: &Path, value: &T) -> Result<()> {
    atomic_write(path, &serde_json::to_vec_pretty(value)?)
}

/// The default when the file is missing or unreadable: a damaged settings file must not stop the launcher.
pub fn read_json_or_default<T: DeserializeOwned + Default>(path: &Path) -> T {
    std::fs::read(path)
        .ok()
        .and_then(|data| serde_json::from_slice(&data).ok())
        .unwrap_or_default()
}

/// A relative path made only of ordinary names, from text that came from a download.
pub fn safe_relative(text: &str) -> Result<PathBuf> {
    let path = Path::new(text);
    let plain = !text.is_empty()
        && !text.contains(['\\', ':', '\0'])
        && path.components().all(|c| matches!(c, Component::Normal(_)));
    if plain {
        return Ok(path.to_path_buf());
    }
    Err(AppError::download(format!(
        "A file list names an unsafe path ({text}). Report this to us"
    )))
}
