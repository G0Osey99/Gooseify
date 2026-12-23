//! The mods folder: ours from the manifest, and whatever jars the player adds.

use std::collections::{BTreeMap, BTreeSet};
use std::io::Read;
use std::path::{Path, PathBuf};

use serde::{Deserialize, Serialize};
use serde_json::Value;

use crate::error::{AppError, Result};
use crate::fsx;
use crate::manifest::{Manifest, ModEntry, ModKind};
use crate::modrinth::{self, Fetched};
use crate::paths::Paths;
use crate::platform::Platform;

#[derive(Debug, Clone, Serialize)]
pub struct Mod {
    pub id: String,
    pub name: String,
    pub description: String,
    pub version: String,
    pub kind: ModKind,
    pub enabled: bool,
    pub required: bool,
    pub author: String,
    pub license: String,
    pub url: Option<String>,
}

#[derive(Debug, Default, Serialize, Deserialize)]
pub struct ModState {
    /// The player's choice for our optional mods.
    #[serde(default)]
    overrides: BTreeMap<String, bool>,
    /// Jar names the launcher put in the mods folder, so it only ever removes its own.
    #[serde(default)]
    pub managed: BTreeSet<String>,
}

impl ModState {
    pub fn load(paths: &Paths) -> Self {
        fsx::read_json_or_default(&paths.mod_state())
    }

    pub fn save(&self, paths: &Paths) -> Result<()> {
        fsx::write_json(&paths.mod_state(), self)
    }

    pub fn enabled(&self, entry: &ModEntry) -> bool {
        entry.required
            || self
                .overrides
                .get(&entry.id)
                .copied()
                .unwrap_or(entry.enabled_by_default)
    }
}

/// What a jar says about itself in `fabric.mod.json`.
#[derive(Debug, Default)]
pub struct JarInfo {
    pub id: String,
    pub name: String,
    pub version: String,
    pub description: String,
    pub author: String,
    pub license: String,
    pub url: Option<String>,
    /// The ids of the mods it can't run without.
    pub needs: Vec<String>,
}

fn text(value: &Value, key: &str) -> String {
    value[key].as_str().unwrap_or_default().to_owned()
}

fn first(value: &Value) -> String {
    let item = value.get(0).unwrap_or(value);
    item.as_str()
        .or_else(|| item["name"].as_str())
        .unwrap_or_default()
        .to_owned()
}

fn not_a_mod(file: &str, reason: &str) -> AppError {
    AppError::unknown(
        format!("{file} can't be added"),
        format!("{reason}. Get the Fabric or Ornithe 1.8.9 build of the mod"),
    )
}

pub fn inspect(path: &Path) -> Result<JarInfo> {
    let file = path
        .file_name()
        .unwrap_or_default()
        .to_string_lossy()
        .into_owned();
    let mut archive = zip::ZipArchive::new(std::fs::File::open(path)?)
        .map_err(|_| not_a_mod(&file, "It isn't a jar file"))?;
    let forge = archive.by_name("mcmod.info").is_ok();
    let mut json = String::new();
    match archive.by_name("fabric.mod.json") {
        Ok(entry) => entry.take(1 << 20).read_to_string(&mut json)?,
        Err(_) if forge => return Err(not_a_mod(&file, "It's a Forge mod")),
        Err(_) => return Err(not_a_mod(&file, "It isn't a Fabric or Ornithe mod")),
    };
    // Loaders accept raw line breaks inside strings; a strict reader doesn't.
    let value: Value = serde_json::from_str(&json.replace(char::is_control, " "))
        .map_err(|_| not_a_mod(&file, "Its mod description is damaged"))?;
    let id = text(&value, "id");
    if id.is_empty() {
        return Err(not_a_mod(&file, "Its mod description has no id"));
    }
    let name = Some(text(&value, "name")).filter(|n| !n.is_empty());
    let url = value["contact"]["homepage"]
        .as_str()
        .filter(|u| u.starts_with("https://"))
        .map(str::to_owned);
    Ok(JarInfo {
        name: name.unwrap_or_else(|| id.clone()),
        version: text(&value, "version"),
        description: text(&value, "description"),
        author: first(&value["authors"]),
        license: first(&value["license"]),
        needs: value["depends"]
            .as_object()
            .map(|needs| needs.keys().cloned().collect())
            .unwrap_or_default(),
        id,
        url,
    })
}

/// A download, and the name its file got in the mods folder.
pub type Named = (String, Fetched);

struct UserJar {
    path: PathBuf,
    /// File name without `.disabled`.
    file: String,
    enabled: bool,
}

impl UserJar {
    fn id(&self) -> String {
        format!("user:{}", self.file.trim_end_matches(".jar"))
    }
}

pub struct Mods<'a> {
    pub paths: &'a Paths,
    pub manifest: &'a Manifest,
    pub platform: Platform,
}

impl Mods<'_> {
    fn user_jars(&self, state: &ModState) -> Result<Vec<UserJar>> {
        let mut jars = Vec::new();
        let Ok(entries) = std::fs::read_dir(self.paths.mods()) else {
            return Ok(jars);
        };
        for entry in entries {
            let path = entry?.path();
            let name = path
                .file_name()
                .unwrap_or_default()
                .to_string_lossy()
                .into_owned();
            let file = name.strip_suffix(".disabled").unwrap_or(&name).to_owned();
            if path.is_file() && file.ends_with(".jar") && !state.managed.contains(&file) {
                let enabled = file == name;
                jars.push(UserJar {
                    path,
                    file,
                    enabled,
                });
            }
        }
        jars.sort_by(|a, b| a.file.cmp(&b.file));
        Ok(jars)
    }

    fn managed_view(&self, entry: &ModEntry, state: &ModState) -> Mod {
        Mod {
            id: entry.id.clone(),
            name: entry.name.clone(),
            description: entry.description.clone(),
            version: entry.version.clone(),
            kind: entry.kind,
            enabled: state.enabled(entry),
            required: entry.required,
            author: entry.author.clone(),
            license: entry.license.clone(),
            url: entry.page.clone(),
        }
    }

    pub fn list(&self) -> Result<Vec<Mod>> {
        let state = ModState::load(self.paths);
        let mut mods: Vec<Mod> = self
            .manifest
            .mods_for(self.platform)
            .map(|m| self.managed_view(m, &state))
            .collect();
        for jar in self.user_jars(&state)? {
            let info = inspect(&jar.path).unwrap_or_else(|_| JarInfo {
                name: jar.file.clone(),
                description: "This file isn't a Fabric mod".into(),
                ..JarInfo::default()
            });
            mods.push(Mod {
                id: jar.id(),
                name: info.name,
                description: info.description,
                version: info.version,
                kind: ModKind::User,
                enabled: jar.enabled,
                required: false,
                author: info.author,
                license: info.license,
                url: info.url,
            });
        }
        Ok(mods)
    }

    pub fn set_enabled(&self, id: &str, enabled: bool) -> Result<()> {
        let mut state = ModState::load(self.paths);
        if let Some(entry) = self.manifest.mods_for(self.platform).find(|m| m.id == id) {
            if entry.required && !enabled {
                return Err(AppError::unknown(
                    format!("{} can't be turned off", entry.name),
                    "The game needs it to run",
                ));
            }
            state.overrides.insert(id.to_owned(), enabled);
            return state.save(self.paths);
        }
        let jar = self.find_user(&state, id)?;
        if jar.enabled != enabled {
            let name = match enabled {
                true => jar.file.clone(),
                false => format!("{}.disabled", jar.file),
            };
            std::fs::rename(&jar.path, self.paths.mods().join(name))?;
        }
        Ok(())
    }

    fn find_user(&self, state: &ModState, id: &str) -> Result<UserJar> {
        self.user_jars(state)?
            .into_iter()
            .find(|j| j.id() == id)
            .ok_or_else(|| AppError::unknown("That mod isn't there", "Reopen the mods page"))
    }

    /// Adds jars the player picked.
    pub fn add(&self, sources: &[PathBuf]) -> Result<()> {
        let sources: Vec<_> = sources.iter().map(|s| (s.as_path(), false)).collect();
        self.copy_in(&sources).map(drop)
    }

    /// Adds downloads from Modrinth. Something they need that is already here stays, and is switched on if it was
    /// off. Gives what was added, and the names of the mods that were switched on.
    pub fn add_fetched(&self, files: Vec<Fetched>) -> Result<(Vec<Named>, Vec<String>)> {
        for file in &files {
            modrinth::fits(file)?;
        }
        let sources: Vec<_> = files.iter().map(|f| (f.path.as_path(), !f.main)).collect();
        let (names, woken) = self.copy_in(&sources)?;
        let added = names.into_iter().zip(files);
        let added = added.filter_map(|(name, file)| Some((name?, file)));
        Ok((added.collect(), woken))
    }

    /// Every jar is checked before anything changes. A spare one is skipped when its mod is here already, which is
    /// switched on if it was off. Gives the file names they got, and the names of the mods switched on.
    fn copy_in(&self, sources: &[(&Path, bool)]) -> Result<(Vec<Option<String>>, Vec<String>)> {
        let state = ModState::load(self.paths);
        let mut taken: BTreeSet<String> = self.manifest.mods.iter().map(|m| m.id.clone()).collect();
        // Mods that are here but off, by the id in their jar: the id the launcher uses, and the name.
        let ours = self.manifest.mods_for(self.platform);
        let mut off: BTreeMap<String, (String, String)> = ours
            .filter(|m| !state.enabled(m))
            .map(|m| (m.id.clone(), (m.id.clone(), m.name.clone())))
            .collect();
        for jar in self.user_jars(&state)? {
            let Ok(info) = inspect(&jar.path) else {
                continue;
            };
            if jar.enabled {
                off.remove(&info.id);
                taken.insert(info.id);
            } else if taken.insert(info.id.clone()) {
                off.insert(info.id, (jar.id(), info.name));
            }
        }
        let mut woken: Vec<(String, String)> = Vec::new();
        let mut copies: Vec<Option<(&Path, PathBuf)>> = Vec::new();
        for (source, spare) in sources {
            let file = source
                .file_name()
                .and_then(|n| n.to_str())
                .unwrap_or_default();
            if !file.to_ascii_lowercase().ends_with(".jar") {
                return Err(not_a_mod(file, "Only .jar files are mods"));
            }
            let info = inspect(source)?;
            if !taken.insert(info.id.clone()) {
                if *spare {
                    woken.extend(off.remove(&info.id));
                    copies.push(None);
                    continue;
                }
                return Err(AppError::unknown(
                    format!("{file} can't be added"),
                    format!("{} is already installed. Remove it first", info.name),
                ));
            }
            if !modrinth::names_match(source)? {
                return Err(not_a_mod(file, "It was made for an older kind of Ornithe"));
            }
            let stem = &file[..file.len() - 4];
            let mut name = format!("{stem}.jar");
            let mut target = self.paths.mods().join(&name);
            // A mod that is off keeps its name, plus `.disabled`.
            let off = self.paths.mods().join(format!("{name}.disabled"));
            let copied = copies.iter().flatten().any(|(_, t)| *t == target);
            if state.managed.contains(&name) || target.exists() || off.exists() || copied {
                name = format!("{stem}-{}.jar", info.id);
                target = self.paths.mods().join(name);
            }
            copies.push(Some((source, target)));
        }
        for (source, target) in copies.iter().flatten() {
            fsx::copy(source, target)?;
        }
        for (id, _) in &woken {
            self.set_enabled(id, true)?;
        }
        let name = |(_, target): (&Path, PathBuf)| target.file_name()?.to_str().map(str::to_owned);
        let names = copies.into_iter().map(|c| c.and_then(name)).collect();
        Ok((names, woken.into_iter().map(|(_, name)| name).collect()))
    }

    /// Moves a player's own jar to the system's bin.
    pub fn remove(&self, id: &str) -> Result<()> {
        let state = ModState::load(self.paths);
        let jar = self.find_user(&state, id)?;
        trash::delete(&jar.path).map_err(|e| {
            AppError::new(
                "disk",
                "The mod couldn't be moved to the bin",
                format!("{e}. Delete it from the mods folder"),
            )
        })
    }
}

/// Puts exactly `wanted` (name, source) of our jars in the mods folder.
pub fn materialize(paths: &Paths, wanted: &[(String, PathBuf)]) -> Result<()> {
    let folder = paths.mods();
    std::fs::create_dir_all(&folder)?;
    let mut state = ModState::load(paths);
    let names: BTreeSet<String> = wanted.iter().map(|(n, _)| n.clone()).collect();
    for stale in state.managed.difference(&names) {
        match std::fs::remove_file(folder.join(stale)) {
            Err(e) if e.kind() != std::io::ErrorKind::NotFound => return Err(e.into()),
            _ => {}
        }
    }
    // Recorded before copying, so an interrupted run still knows which files are ours.
    state.managed = names;
    state.save(paths)?;
    for (name, source) in wanted {
        let target = folder.join(name);
        if !same_file(source, &target) {
            let temp = fsx::temp_path(&target);
            std::fs::copy(source, &temp)?;
            std::fs::rename(&temp, &target)?;
        }
    }
    Ok(())
}

/// A copy keeps its source's size and is newer, which is enough to leave it alone.
fn same_file(source: &Path, target: &Path) -> bool {
    let (Ok(a), Ok(b)) = (std::fs::metadata(source), std::fs::metadata(target)) else {
        return false;
    };
    a.len() == b.len() && matches!((a.modified(), b.modified()), (Ok(x), Ok(y)) if y >= x)
}

#[cfg(test)]
pub mod tests {
    use super::*;
    use crate::manifest::SHIPPED;
    use std::io::Write;

    pub fn jar(path: &Path, entry: &str, content: &str) {
        let mut writer = zip::ZipWriter::new(std::fs::File::create(path).unwrap());
        writer
            .start_file(entry, zip::write::SimpleFileOptions::default())
            .unwrap();
        writer.write_all(content.as_bytes()).unwrap();
        writer.finish().unwrap();
    }

    #[test]
    fn user_mods_are_added_listed_and_switched_off_but_bad_jars_are_refused() {
        let dir = tempfile::tempdir().unwrap();
        let paths = Paths::new(dir.path().join("data"));
        let manifest = Manifest::parse(SHIPPED.as_bytes()).unwrap();
        let mods = Mods {
            paths: &paths,
            manifest: &manifest,
            platform: Platform::MacArm64,
        };
        let good = dir.path().join("zoom.jar");
        jar(
            &good,
            "fabric.mod.json",
            "{\"id\":\"zoom\",\"name\":\"Zoom\",\"description\":\"two\nlines\"}",
        );
        let forge = dir.path().join("forge.jar");
        jar(&forge, "mcmod.info", "[]");

        let error = mods.add(&[good.clone(), forge]).unwrap_err();
        assert!(error.detail.starts_with("It's a Forge mod"));
        assert!(!paths.mods().join("zoom.jar").exists());

        mods.add(std::slice::from_ref(&good)).unwrap();
        assert!(mods.add(&[good]).is_err(), "the same mod twice");
        mods.set_enabled("user:zoom", false).unwrap();
        let listed = mods.list().unwrap();
        let zoom = listed.iter().find(|m| m.id == "user:zoom").unwrap();
        assert_eq!(
            (zoom.name.as_str(), zoom.enabled, zoom.kind),
            ("Zoom", false, ModKind::User)
        );
        let namesake = dir.path().join("other").join("zoom.jar");
        std::fs::create_dir_all(namesake.parent().unwrap()).unwrap();
        jar(
            &namesake,
            "fabric.mod.json",
            "{\"id\":\"lens\",\"name\":\"Lens\"}",
        );
        mods.add(&[namesake]).unwrap();
        assert!(paths.mods().join("zoom-lens.jar").exists());
        assert!(paths.mods().join("zoom.jar.disabled").exists());

        assert!(mods.set_enabled("pylon", false).is_err());
        mods.set_enabled("sarcio", false).unwrap();
        assert!(!mods
            .list()
            .unwrap()
            .iter()
            .any(|m| m.id == "sarcio" && m.enabled));
    }

    #[test]
    fn only_our_own_jars_are_cleaned_up() {
        let dir = tempfile::tempdir().unwrap();
        let paths = Paths::new(dir.path().join("data"));
        let source = dir.path().join("src.jar");
        std::fs::write(&source, "x").unwrap();
        materialize(&paths, &[("old.jar".into(), source.clone())]).unwrap();
        std::fs::write(paths.mods().join("mine.jar"), "y").unwrap();
        materialize(&paths, &[("new.jar".into(), source)]).unwrap();
        assert!(!paths.mods().join("old.jar").exists());
        assert!(paths.mods().join("new.jar").exists() && paths.mods().join("mine.jar").exists());
    }
}
