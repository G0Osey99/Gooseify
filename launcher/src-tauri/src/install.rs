//! Turns a manifest into files on disk and everything needed to start the game.

use std::collections::BTreeSet;
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::time::Duration;

use crate::download::{missing, Downloader, Item};
use crate::error::{blocking, AppError, Result};
use crate::hash::{Checksum, VerifiedCache};
use crate::java;
use crate::manifest::{Manifest, ModEntry, ModKind};
use crate::mods::{self, ModState};
use crate::mojang::{self, AssetIndex, Version};
use crate::paths::Paths;
use crate::platform::Platform;
use crate::{archive, fsx};

const RESOURCES: &str = "https://resources.download.minecraft.net";
const BACKOFF: Duration = Duration::from_millis(if cfg!(test) { 1 } else { 500 });
const LOG_CONFIG: &str = include_str!("log4j.xml");

/// What to tell the player while files are being fetched.
pub trait Progress: Send + Sync {
    fn checking(&self, step: &str);
    fn downloading(&self, step: &str, done: u64, total: u64);
}

/// Everything the launch needs from the install.
#[derive(Debug, Clone)]
pub struct Installed {
    pub java: PathBuf,
    pub classpath: Vec<PathBuf>,
    pub main_class: String,
    pub loader_jvm_args: Vec<String>,
    pub game_arguments: String,
    pub asset_index: String,
    pub assets: PathBuf,
    pub natives: PathBuf,
    pub log_config: PathBuf,
    pub minecraft_version: String,
    pub mod_version: Option<String>,
    pub warnings: Vec<String>,
    /// Names of the mods that couldn't be had, which the game starts without.
    pub left_out: Vec<String>,
}

pub struct Installer<'a> {
    pub paths: &'a Paths,
    pub http: &'a reqwest::Client,
    pub cache: Arc<VerifiedCache>,
    pub manifest: &'a Manifest,
    pub platform: Platform,
    pub progress: &'a dyn Progress,
    /// A local jar of our mod, for development builds.
    pub local_mod: Option<PathBuf>,
    /// Go on without the mods the game can run without, when they can't be downloaded.
    pub leave_out: bool,
}

struct Wanted {
    id: String,
    name: String,
    file: String,
    source: PathBuf,
}

#[derive(Default)]
struct Mods {
    wanted: Vec<Wanted>,
    items: Vec<Item>,
    version: Option<String>,
    warnings: Vec<String>,
}

impl Mods {
    /// Takes out the mods whose files are `gone`, and those that need one of them. Gives their names.
    fn leave_out(&mut self, gone: &[PathBuf]) -> Vec<String> {
        let mut ids: BTreeSet<String> = self
            .wanted
            .iter()
            .filter(|m| gone.contains(&m.source))
            .map(|m| m.id.clone())
            .collect();
        loop {
            let before = ids.len();
            for wanted in &self.wanted {
                let needs = || mods::inspect(&wanted.source).map_or(vec![], |jar| jar.needs);
                if !ids.contains(&wanted.id) && needs().iter().any(|id| ids.contains(id)) {
                    ids.insert(wanted.id.clone());
                }
            }
            if ids.len() == before {
                break;
            }
        }
        let mut names = Vec::new();
        self.wanted.retain(|m| {
            let out = ids.contains(&m.id);
            if out {
                names.push(m.name.clone());
            }
            !out
        });
        names
    }
}

impl Installer<'_> {
    pub async fn run(&self) -> Result<Installed> {
        self.progress.checking("Checking files");
        let version = self.version().await?;
        let index = self.asset_index(&version).await?;
        let replaced: Vec<&str> = self
            .manifest
            .loader
            .libraries
            .iter()
            .map(|l| mojang::module(&l.name))
            .collect();
        let excluded = &self.manifest.excluded_libraries;
        let libraries = mojang::select(&version, self.platform, excluded, &replaced);

        let mut classpath = Vec::new();
        let mut items = Vec::new();
        for library in &self.manifest.loader.libraries {
            let path = self
                .paths
                .libraries()
                .join(fsx::safe_relative(&library.path)?);
            items.push(Item {
                mirror: library.mirror.clone(),
                ..pinned(&library.url, path.clone(), &library.sha1, library.size)
            });
            classpath.push(path);
        }
        for artifact in &libraries.classpath {
            let item = self.library(artifact)?;
            classpath.push(item.path.clone());
            items.push(item);
        }
        let natives: Vec<Item> = libraries
            .natives
            .iter()
            .map(|a| self.library(a))
            .collect::<Result<_>>()?;
        items.extend(natives.iter().cloned());

        let client = self
            .version_dir()
            .join(format!("{}.jar", self.manifest.minecraft.version));
        let download = &version.downloads.client;
        items.push(pinned(
            &download.url,
            client.clone(),
            &download.sha1,
            download.size,
        ));
        classpath.push(client);
        items.extend(self.assets(&index));
        let mut mods = self.mods()?;
        items.append(&mut mods.items);

        let java = self.java().await?;
        let gone = self.fetch("Downloading Minecraft", items).await?;
        let left_out = match gone.is_empty() {
            true => Vec::new(),
            false => mods.leave_out(&gone),
        };

        self.progress.checking("Installing");
        let natives_dir = self.extract_natives(natives).await?;
        let log_config = self.paths.assets().join("log_configs").join("gooseify.xml");
        fsx::atomic_write(&log_config, LOG_CONFIG.as_bytes())?;
        self.place(mods.wanted).await?;
        Ok(Installed {
            java,
            classpath,
            main_class: self.manifest.loader.main_class.clone(),
            loader_jvm_args: self.manifest.loader.jvm_args.clone(),
            game_arguments: version.minecraft_arguments,
            asset_index: version.asset_index.id,
            assets: self.paths.assets(),
            natives: natives_dir,
            log_config,
            minecraft_version: self.manifest.minecraft.version.clone(),
            mod_version: mods.version,
            warnings: mods.warnings,
            left_out,
        })
    }

    fn version_dir(&self) -> PathBuf {
        self.paths.versions().join(&self.manifest.minecraft.version)
    }

    fn library(&self, artifact: &mojang::Artifact) -> Result<Item> {
        let path = self
            .paths
            .libraries()
            .join(fsx::safe_relative(&artifact.path)?);
        Ok(pinned(&artifact.url, path, &artifact.sha1, artifact.size))
    }

    /// Gives the paths of the optional items that couldn't be had.
    async fn fetch(&self, step: &str, items: Vec<Item>) -> Result<Vec<PathBuf>> {
        let wanted = missing(items, self.cache.clone()).await?;
        if wanted.is_empty() {
            return Ok(Vec::new());
        }
        let total = wanted.iter().map(|i| i.size).sum();
        self.progress.downloading(step, 0, total);
        let downloader = Downloader {
            http: self.http,
            cache: &self.cache,
            backoff: BACKOFF,
        };
        let report = |done| self.progress.downloading(step, done, total);
        let outcome = downloader.fetch_all(&wanted, &report).await;
        // Saved even after a failure, so what did arrive isn't read again.
        self.cache.save()?;
        outcome
    }

    /// Fetches one pinned JSON file and returns its content.
    async fn document(&self, step: &str, item: Item) -> Result<Vec<u8>> {
        let path = item.path.clone();
        self.fetch(step, vec![item]).await?;
        Ok(tokio::fs::read(path).await?)
    }

    async fn version(&self) -> Result<Version> {
        let mc = &self.manifest.minecraft;
        let path = self.version_dir().join(format!("{}.json", mc.version));
        let item = pinned(&mc.url, path, &mc.sha1, mc.size);
        Ok(serde_json::from_slice(
            &self.document("Downloading Minecraft", item).await?,
        )?)
    }

    async fn asset_index(&self, version: &Version) -> Result<AssetIndex> {
        let index = &version.asset_index;
        let name = format!("indexes/{}.json", index.id);
        let path = self.paths.assets().join(fsx::safe_relative(&name)?);
        let item = pinned(&index.url, path, &index.sha1, index.size);
        Ok(serde_json::from_slice(
            &self.document("Downloading Minecraft", item).await?,
        )?)
    }

    fn assets(&self, index: &AssetIndex) -> Vec<Item> {
        let objects = self.paths.assets().join("objects");
        index
            .objects
            .values()
            .filter_map(|object| {
                let relative = object.relative()?;
                let path = objects.join(&relative[..2]).join(&object.hash);
                let url = format!("{RESOURCES}/{relative}");
                Some(pinned(&url, path, &object.hash, object.size))
            })
            .collect()
    }

    async fn java(&self) -> Result<PathBuf> {
        let build = self.manifest.java_for(self.platform)?;
        let runtime = java::runtime(self.paths, build, self.platform);
        if !runtime.installed() {
            self.fetch("Downloading Java", vec![runtime.archive.clone()])
                .await?;
            self.progress.checking("Unpacking Java");
            runtime.unpack().await?;
        }
        Ok(runtime.executable)
    }

    fn mods(&self) -> Result<Mods> {
        let state = ModState::load(self.paths);
        let mut mods = Mods::default();
        for entry in self.manifest.mods_for(self.platform) {
            if state.enabled(entry) {
                self.plan_mod(entry, &mut mods)?;
            }
        }
        Ok(mods)
    }

    fn plan_mod(&self, entry: &ModEntry, mods: &mut Mods) -> Result<()> {
        let ours = entry.kind == ModKind::Gooseify;
        if let Some(local) = self.local_mod.as_ref().filter(|_| ours) {
            if !local.is_file() {
                return Err(AppError::unknown(
                    "The local mod jar isn't there",
                    "Fix GOOSEIFY_MOD_JAR or unset it",
                ));
            }
            mods.wanted.push(Wanted {
                id: entry.id.clone(),
                name: entry.name.clone(),
                file: "gooseify-local.jar".into(),
                source: local.clone(),
            });
            mods.version = Some(entry.version.clone());
            return Ok(());
        }
        let (Some(url), Some(sha512)) = (&entry.url, &entry.sha512) else {
            mods.warnings.push(format!(
                "{} {} has no released jar yet: starting without it",
                entry.name, entry.version
            ));
            return Ok(());
        };
        let prefix: String = sha512
            .chars()
            .take(16)
            .filter(char::is_ascii_hexdigit)
            .collect();
        let stored = self
            .paths
            .mod_store()
            .join(prefix)
            .join(fsx::safe_relative(&entry.file)?);
        mods.items.push(Item {
            url: url.clone(),
            mirror: None,
            path: stored.clone(),
            checksum: Checksum::Sha512(sha512.clone()),
            size: entry.size,
            optional: self.leave_out && !entry.required,
        });
        mods.wanted.push(Wanted {
            id: entry.id.clone(),
            name: entry.name.clone(),
            file: entry.file.clone(),
            source: stored,
        });
        if ours {
            mods.version = Some(entry.version.clone());
        }
        Ok(())
    }

    async fn extract_natives(&self, natives: Vec<Item>) -> Result<PathBuf> {
        let dir = self.paths.natives();
        let target = dir.clone();
        blocking(move || {
            std::fs::create_dir_all(&target)?;
            for item in natives {
                let file = std::fs::File::open(&item.path)?;
                archive::unzip(std::io::BufReader::new(file), &target, 0, "META-INF/")?;
            }
            Ok(())
        })
        .await?;
        Ok(dir)
    }

    async fn place(&self, wanted: Vec<Wanted>) -> Result<()> {
        let paths = self.paths.clone();
        let wanted: Vec<_> = wanted.into_iter().map(|m| (m.file, m.source)).collect();
        let seeds = self.manifest.seeds.clone();
        blocking(move || {
            mods::materialize(&paths, &wanted)?;
            for seed in seeds {
                let path = paths.game().join(fsx::safe_relative(&seed.path)?);
                if !path.exists() {
                    fsx::atomic_write(&path, seed.text.as_bytes())?;
                }
            }
            Ok(())
        })
        .await
    }
}

fn pinned(url: &str, path: impl AsRef<Path>, sha1: &str, size: u64) -> Item {
    Item {
        url: url.to_owned(),
        mirror: None,
        path: path.as_ref().to_path_buf(),
        checksum: Checksum::Sha1(sha1.to_owned()),
        size,
        optional: false,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::mods::tests::jar;

    #[test]
    fn a_mod_that_needs_a_missing_one_is_left_out_with_it() {
        let dir = tempfile::tempdir().unwrap();
        let wanted = |id: &str, needs: &str| {
            let source = dir.path().join(format!("{id}.jar"));
            if id != "engine" {
                let about = format!(r#"{{"id":"{id}","depends":{{{needs}}}}}"#);
                jar(&source, "fabric.mod.json", &about);
            }
            Wanted {
                id: id.into(),
                name: id.to_uppercase(),
                file: format!("{id}.jar"),
                source,
            }
        };
        let mut mods = Mods {
            wanted: vec![
                wanted("sky", r#""extras":"*""#),
                wanted("engine", ""),
                wanted("extras", r#""engine":"*""#),
                wanted("alone", r#""minecraft":"1.8.9""#),
            ],
            ..Mods::default()
        };
        let gone = [dir.path().join("engine.jar")];
        assert_eq!(mods.leave_out(&gone), ["SKY", "ENGINE", "EXTRAS"]);
        assert_eq!(mods.wanted.len(), 1);
        assert_eq!(mods.wanted[0].id, "alone");
    }
}
