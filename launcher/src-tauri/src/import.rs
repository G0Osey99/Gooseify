//! Bringing settings over from other launchers. Copies only; account files are never opened.

use std::path::{Path, PathBuf};
use std::time::{SystemTime, UNIX_EPOCH};

use serde::{Deserialize, Serialize};

use crate::error::{AppError, Result};
use crate::fsx;
use crate::options;
use crate::paths::Paths;

/// The only things ever read from another launcher.
const OPTIONS: &str = "options.txt";
const SERVERS: &str = "servers.dat";
const PACKS: &str = "resourcepacks";

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ImportSource {
    pub id: String,
    pub name: String,
    pub options: bool,
    pub servers: bool,
    pub resource_packs: u32,
}

#[derive(Debug, Clone, Copy, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImportChoice {
    pub options: bool,
    pub servers: bool,
    pub resource_packs: bool,
}

pub struct Roots {
    pub home: PathBuf,
    /// `~/Library/Application Support` or `%APPDATA%`.
    pub data: PathBuf,
    pub mac: bool,
}

impl Roots {
    pub fn system() -> Result<Self> {
        match (dirs::home_dir(), dirs::data_dir()) {
            (Some(home), Some(data)) => Ok(Self {
                home,
                data,
                mac: cfg!(target_os = "macos"),
            }),
            _ => Err(AppError::new(
                "disk",
                "Your home folder wasn't found",
                "Copy the files by hand",
            )),
        }
    }

    fn candidates(&self) -> Vec<(String, String, PathBuf)> {
        let vanilla = self
            .data
            .join(if self.mac { "minecraft" } else { ".minecraft" });
        let lunar = self.home.join(".lunarclient");
        let mut all: Vec<(String, String, PathBuf)> = [
            ("vanilla", "Minecraft Launcher", vanilla),
            (
                "lunar",
                "Lunar Client",
                lunar.join("offline").join("multiver"),
            ),
            (
                "lunar-1.8",
                "Lunar Client 1.8",
                lunar.join("offline").join("1.8"),
            ),
            (
                "lunar-profile",
                "Lunar Client profile",
                lunar.join("profiles").join("1.8"),
            ),
            (
                "badlion",
                "Badlion Client",
                self.data.join("Badlion Client"),
            ),
            ("feather", "Feather", self.data.join(".feather")),
            (
                "oneclient",
                "OneClient",
                self.data.join("Polyfrost/OneClient/.minecraft"),
            ),
            (
                "alpine",
                "Alpine Client",
                self.data.join("alpineclient/minecraft"),
            ),
        ]
        .into_iter()
        .map(|(id, name, path)| (id.to_owned(), name.to_owned(), path))
        .collect();
        for (prefix, name) in [("prism", "PrismLauncher"), ("multimc", "MultiMC")] {
            all.extend(instances(
                prefix,
                name,
                &self.data.join(name).join("instances"),
            ));
        }
        all
    }
}

fn instances(prefix: &str, launcher: &str, folder: &Path) -> Vec<(String, String, PathBuf)> {
    let mut found: Vec<_> = std::fs::read_dir(folder)
        .into_iter()
        .flatten()
        .filter_map(|e| {
            let dir = e.ok()?.path();
            let name = dir.file_name()?.to_str()?.to_owned();
            let game = [".minecraft", "minecraft"]
                .iter()
                .map(|d| dir.join(d))
                .find(|d| d.is_dir())?;
            Some((
                format!("{prefix}:{name}"),
                format!("{launcher}: {name}"),
                game,
            ))
        })
        .collect();
    found.sort();
    found
}

/// Pack files and folders, never links.
fn packs(game: &Path) -> Vec<PathBuf> {
    std::fs::read_dir(game.join(PACKS))
        .into_iter()
        .flatten()
        .filter_map(|e| {
            let entry = e.ok()?;
            let kind = entry.file_type().ok()?;
            let path = entry.path();
            let zip = path
                .extension()
                .is_some_and(|x| x.eq_ignore_ascii_case("zip"));
            (kind.is_dir() || (kind.is_file() && zip)).then_some(path)
        })
        .collect()
}

fn is_file(path: &Path) -> bool {
    std::fs::symlink_metadata(path).is_ok_and(|m| m.is_file())
}

fn describe(id: String, name: String, game: &Path) -> Option<ImportSource> {
    let source = ImportSource {
        options: is_file(&game.join(OPTIONS)),
        servers: is_file(&game.join(SERVERS)),
        resource_packs: u32::try_from(packs(game).len()).unwrap_or(u32::MAX),
        id,
        name,
    };
    (source.options || source.servers || source.resource_packs > 0).then_some(source)
}

pub fn sources(roots: &Roots) -> Vec<ImportSource> {
    roots
        .candidates()
        .into_iter()
        .filter_map(|(id, name, game)| describe(id, name, &game))
        .collect()
}

fn copy_tree(from: &Path, to: &Path) -> Result<()> {
    let meta = std::fs::symlink_metadata(from)?;
    if meta.is_dir() {
        std::fs::create_dir_all(to)?;
        for entry in std::fs::read_dir(from)? {
            let entry = entry?;
            copy_tree(&entry.path(), &to.join(entry.file_name()))?;
        }
    } else if meta.is_file() {
        if let Some(parent) = to.parent() {
            std::fs::create_dir_all(parent)?;
        }
        let temp = fsx::temp_path(to);
        std::fs::copy(from, &temp)?;
        std::fs::rename(temp, to)?;
    }
    Ok(())
}

/// Copies `from` over `relative` in the game folder, keeping what was there in `backup`.
fn bring(from: &Path, paths: &Paths, backup: &Path, relative: &Path) -> Result<()> {
    let target = paths.game().join(relative);
    if target.exists() {
        copy_tree(&target, &backup.join(relative))?;
    }
    copy_tree(from, &target)
}

pub fn import(roots: &Roots, paths: &Paths, id: &str, choice: ImportChoice) -> Result<()> {
    let (_, _, game) = roots
        .candidates()
        .into_iter()
        .find(|(candidate, _, _)| candidate == id)
        .ok_or_else(|| AppError::unknown("That launcher wasn't found", "Reopen the import page"))?;
    let stamp = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_millis();
    let backup = paths.backups().join(stamp.to_string());
    for (wanted, name) in [(choice.options, OPTIONS), (choice.servers, SERVERS)] {
        if wanted && is_file(&game.join(name)) {
            bring(&game.join(name), paths, &backup, Path::new(name))?;
        }
    }
    let brought = paths.game().join(OPTIONS);
    if choice.options && is_file(&game.join(OPTIONS)) {
        // Read as text only here: one that isn't text stays the copy it is.
        if let Ok(text) = std::fs::read_to_string(&brought) {
            fsx::atomic_write(&brought, options::for_1_8(&text).as_bytes())?;
        }
    }
    if choice.resource_packs {
        for pack in packs(&game) {
            if let Some(name) = pack.file_name() {
                bring(&pack, paths, &backup, &Path::new(PACKS).join(name))?;
            }
        }
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn finds_launchers_copies_only_game_files_and_backs_up() {
        let dir = tempfile::tempdir().unwrap();
        let roots = Roots {
            home: dir.path().join("home"),
            data: dir.path().join("data"),
            mac: true,
        };
        let vanilla = roots.data.join("minecraft");
        let prism = roots.data.join("PrismLauncher/instances/PvP/.minecraft");
        std::fs::create_dir_all(vanilla.join("resourcepacks/pack")).unwrap();
        std::fs::create_dir_all(&prism).unwrap();
        std::fs::write(
            vanilla.join("options.txt"),
            "new\nkey_key.drop:key.keyboard.g\n",
        )
        .unwrap();
        std::fs::write(vanilla.join("resourcepacks/pack/pack.mcmeta"), "{}").unwrap();
        std::fs::write(vanilla.join("launcher_accounts.json"), "secret").unwrap();
        std::fs::write(prism.join("servers.dat"), "s").unwrap();

        let found = sources(&roots);
        let ids: Vec<_> = found.iter().map(|s| s.id.as_str()).collect();
        assert_eq!(ids, ["vanilla", "prism:PvP"]);
        assert_eq!((found[0].options, found[0].resource_packs), (true, 1));

        let paths = Paths::new(dir.path().join("gooseify"));
        std::fs::create_dir_all(paths.game()).unwrap();
        std::fs::write(paths.game().join("options.txt"), "old").unwrap();
        let all = ImportChoice {
            options: true,
            servers: true,
            resource_packs: true,
        };
        import(&roots, &paths, "vanilla", all).unwrap();
        assert_eq!(
            std::fs::read_to_string(paths.game().join("options.txt")).unwrap(),
            "new\nkey_key.drop:34\n"
        );
        assert!(paths.game().join("resourcepacks/pack/pack.mcmeta").exists());
        assert!(!paths.game().join("launcher_accounts.json").exists());
        let backup = std::fs::read_dir(paths.backups())
            .unwrap()
            .next()
            .unwrap()
            .unwrap()
            .path();
        assert_eq!(
            std::fs::read_to_string(backup.join("options.txt")).unwrap(),
            "old"
        );
        assert!(import(&roots, &paths, "../x", all).is_err());
    }
}
