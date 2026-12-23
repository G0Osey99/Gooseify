//! The resource packs folder, and which packs the game has switched on in `options.txt`.

use std::io::Read;
use std::path::{Path, PathBuf};

use base64::prelude::{Engine, BASE64_STANDARD};
use serde::Serialize;
use serde_json::Value;

use crate::error::{AppError, Result};
use crate::fsx;
use crate::manifest::Manifest;
use crate::paths::Paths;

/// The pack format of 1.8.9. The game drops others from its list unless told they're wanted.
const FORMAT: i64 = 1;
const ICON_LIMIT: u64 = 256 * 1024;
const ON: &str = "resourcePacks:";
const ODD: &str = "incompatibleResourcePacks:";

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct Pack {
    /// The file's name, which is what the game calls it.
    pub id: String,
    pub name: String,
    pub description: String,
    /// `pack.png` as a data address.
    pub icon: Option<String>,
    pub enabled: bool,
}

/// Text without Minecraft's colour codes.
fn plain(text: &str) -> String {
    let mut out = String::new();
    let mut chars = text.chars();
    while let Some(c) = chars.next() {
        match c {
            '§' => drop(chars.next()),
            c if c.is_control() => out.push(' '),
            c => out.push(c),
        }
    }
    out.trim().to_owned()
}

fn description(value: &Value) -> String {
    match value {
        Value::String(text) => plain(text),
        Value::Array(parts) => parts.iter().map(description).collect(),
        Value::Object(part) => {
            let own = part.get("text").map(description).unwrap_or_default();
            own + &part.get("extra").map(description).unwrap_or_default()
        }
        _ => String::new(),
    }
}

/// The two files that say what a pack is, from a zip or a folder.
fn read(path: &Path, name: &str, limit: u64) -> Option<Vec<u8>> {
    let mut data = Vec::new();
    if path.is_dir() {
        let file = std::fs::File::open(path.join(name)).ok()?;
        file.take(limit + 1).read_to_end(&mut data).ok()?;
    } else {
        let mut zip = zip::ZipArchive::new(std::fs::File::open(path).ok()?).ok()?;
        let file = zip.by_name(name).ok()?;
        file.take(limit + 1).read_to_end(&mut data).ok()?;
    }
    (data.len() as u64 <= limit).then_some(data)
}

struct Meta {
    format: i64,
    description: String,
}

fn meta(path: &Path) -> Option<Meta> {
    let data = read(path, "pack.mcmeta", 1 << 20)?;
    let text = String::from_utf8_lossy(&data);
    let text = text.trim_start_matches('\u{feff}');
    let value: Value = serde_json::from_str(&text.replace(char::is_control, " ")).ok()?;
    Some(Meta {
        format: value["pack"]["pack_format"].as_i64().unwrap_or(FORMAT),
        description: description(&value["pack"]["description"]),
    })
}

fn not_a_pack(file: &str, reason: &str) -> AppError {
    AppError::unknown(format!("{file} can't be added"), reason)
}

/// Whether the game would see it as a pack.
fn check(path: &Path, file: &str) -> Result<()> {
    if meta(path).is_some() {
        return Ok(());
    }
    let zip = std::fs::File::open(path)
        .ok()
        .and_then(|f| zip::ZipArchive::new(f).ok())
        .ok_or_else(|| not_a_pack(file, "It isn't a zip file"))?;
    let inside = zip
        .file_names()
        .any(|n| n.is_ok_and(|n| n.ends_with("/pack.mcmeta")));
    Err(not_a_pack(
        file,
        if inside {
            "The pack is inside a folder or another zip. Unzip it and add what's inside"
        } else {
            "It isn't a resource pack"
        },
    ))
}

/// The names in one of the two lists of `options.txt`.
fn names(options: &str, key: &str) -> Vec<String> {
    options
        .lines()
        .find_map(|line| line.strip_prefix(key))
        .and_then(|list| serde_json::from_str(list).ok())
        .unwrap_or_default()
}

fn with_names(options: &str, key: &str, names: &[String]) -> Result<String> {
    let line = format!("{key}{}", serde_json::to_string(names)?);
    let mut found = false;
    let mut lines: Vec<String> = options
        .lines()
        .map(|old| {
            if !old.starts_with(key) {
                return old.to_owned();
            }
            found = true;
            line.clone()
        })
        .collect();
    if !found {
        lines.push(line);
    }
    Ok(lines.join("\n") + "\n")
}

pub struct Packs<'a> {
    pub paths: &'a Paths,
    pub manifest: &'a Manifest,
}

impl Packs<'_> {
    fn options_file(&self) -> PathBuf {
        self.paths.game().join("options.txt")
    }

    /// The game's options, or what a new install starts with.
    fn options(&self) -> Result<String> {
        match std::fs::read(self.options_file()) {
            Ok(data) => Ok(String::from_utf8_lossy(&data).into_owned()),
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => {
                let mut seeds = self.manifest.seeds.iter();
                let seed = seeds.find(|s| s.path == "options.txt");
                Ok(seed.map(|s| s.text.clone()).unwrap_or_default())
            }
            Err(e) => Err(e.into()),
        }
    }

    pub fn list(&self) -> Result<Vec<Pack>> {
        let Ok(entries) = std::fs::read_dir(self.paths.packs()) else {
            return Ok(Vec::new());
        };
        let on = names(&self.options()?, ON);
        let mut packs = Vec::new();
        for entry in entries {
            let path = entry?.path();
            let Some(id) = path.file_name().and_then(|n| n.to_str()).map(str::to_owned) else {
                continue;
            };
            let zip = path.is_file() && id.to_ascii_lowercase().ends_with(".zip");
            let Some(meta) = (zip || path.is_dir()).then(|| meta(&path)).flatten() else {
                continue;
            };
            let icon = read(&path, "pack.png", ICON_LIMIT);
            packs.push(Pack {
                name: plain(if zip { &id[..id.len() - 4] } else { &id }),
                description: meta.description,
                icon: icon.map(|i| format!("data:image/png;base64,{}", BASE64_STANDARD.encode(i))),
                enabled: on.contains(&id),
                id,
            });
        }
        packs.sort_by_key(|p| (!p.enabled, p.name.to_lowercase()));
        Ok(packs)
    }

    fn find(&self, id: &str) -> Result<PathBuf> {
        let path = self.paths.packs().join(fsx::safe_relative(id)?);
        if path.parent() == Some(&self.paths.packs()) && path.exists() {
            return Ok(path);
        }
        Err(AppError::unknown(
            "That pack isn't there",
            "Reopen this page",
        ))
    }

    /// Only while the game is closed: it writes its own list over this when it ends.
    pub fn set_enabled(&self, id: &str, enabled: bool) -> Result<()> {
        let path = self.find(id)?;
        let odd = meta(&path).is_some_and(|m| m.format != FORMAT);
        let mut options = self.options()?;
        for (key, wanted) in [(ON, enabled), (ODD, enabled && odd)] {
            let mut list = names(&options, key);
            list.retain(|name| name != id);
            // The last one is drawn over the others.
            if wanted {
                list.push(id.to_owned());
            }
            options = with_names(&options, key, &list)?;
        }
        fsx::atomic_write(&self.options_file(), options.as_bytes())
    }

    /// Every file is checked before any is copied. Gives the names they got.
    pub fn add(&self, sources: &[PathBuf]) -> Result<Vec<String>> {
        let mut copies: Vec<(&PathBuf, PathBuf, String)> = Vec::new();
        for source in sources {
            let file = source.file_name().and_then(|n| n.to_str());
            let file = fsx::plain_name(file.unwrap_or_default());
            if !file.to_ascii_lowercase().ends_with(".zip") {
                return Err(not_a_pack(&file, "A resource pack is a .zip file"));
            }
            check(source, &file)?;
            let target = self.paths.packs().join(&file);
            if target.exists() || copies.iter().any(|(_, t, _)| *t == target) {
                return Err(not_a_pack(&file, "It's already there. Remove it first"));
            }
            copies.push((source, target, file));
        }
        for (source, target, _) in &copies {
            fsx::copy(source, target)?;
        }
        Ok(copies.into_iter().map(|(_, _, file)| file).collect())
    }

    /// Moves a pack to the system's bin.
    pub fn remove(&self, id: &str) -> Result<()> {
        let path = self.find(id)?;
        trash::delete(&path).map_err(|e| {
            AppError::new(
                "disk",
                "The pack couldn't be moved to the bin",
                format!("{e}. Delete it from the resource packs folder"),
            )
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::manifest::SHIPPED;
    use crate::mods::tests::jar as zip_with;

    #[test]
    fn packs_are_added_listed_and_switched_on_in_the_games_own_list() {
        let dir = tempfile::tempdir().unwrap();
        let paths = Paths::new(dir.path().join("data"));
        let manifest = Manifest::parse(SHIPPED.as_bytes()).unwrap();
        let packs = Packs {
            paths: &paths,
            manifest: &manifest,
        };
        let good = dir.path().join("§bBlue §lPack.zip");
        let mcmeta = "\u{feff}{\"pack\":{\"pack_format\":1,\"description\":\"§aGreen\n16x\"}}";
        zip_with(&good, "pack.mcmeta", mcmeta);
        let new = dir.path().join("New.zip");
        let mcmeta = r#"{"pack":{"pack_format":3,"description":{"text":"a","extra":["b"]}}}"#;
        zip_with(&new, "pack.mcmeta", mcmeta);
        let nested = dir.path().join("Nested.zip");
        zip_with(&nested, "Nested/pack.mcmeta", "{}");

        let error = packs.add(&[good.clone(), nested]).unwrap_err();
        assert!(error.detail.contains("inside a folder"));
        assert!(packs.list().unwrap().is_empty());
        assert_eq!(packs.add(&[good.clone(), new]).unwrap().len(), 2);
        assert!(packs.add(&[good]).is_err(), "the same pack twice");

        packs.set_enabled("§bBlue §lPack.zip", true).unwrap();
        packs.set_enabled("New.zip", true).unwrap();
        let options = std::fs::read_to_string(paths.game().join("options.txt")).unwrap();
        assert!(
            options.starts_with("maxFps:260\n"),
            "a new install's options"
        );
        assert_eq!(names(&options, ON), ["§bBlue §lPack.zip", "New.zip"]);
        assert_eq!(names(&options, ODD), ["New.zip"]);

        packs.set_enabled("New.zip", false).unwrap();
        let listed = packs.list().unwrap();
        let shown: Vec<_> = listed
            .iter()
            .map(|p| (p.name.as_str(), p.description.as_str(), p.enabled))
            .collect();
        assert_eq!(
            shown,
            [("Blue Pack", "Green 16x", true), ("New", "ab", false)]
        );
        assert!(packs.set_enabled("../../settings.json", true).is_err());
    }

    #[test]
    fn other_options_stay_as_they_are() {
        let before = "fov:0.5\nresourcePacks:[\"a.zip\"]\nlastServer:x:1";
        let after = with_names(before, ON, &["b \"c\".zip".into()]).unwrap();
        assert_eq!(
            after,
            "fov:0.5\nresourcePacks:[\"b \\\"c\\\".zip\"]\nlastServer:x:1\n"
        );
        assert_eq!(names(&after, ON), ["b \"c\".zip"]);
    }
}
