//! Finding mods and resource packs on Modrinth, and downloading them with what they need.
//!
//! Files come from Modrinth as their authors published them. Nothing here is copied into Gooseify.

use std::collections::{BTreeMap, BTreeSet, VecDeque};
use std::io::Read;
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::time::Duration;

use serde::{Deserialize, Serialize};
use serde_json::Value;

use crate::download::{Downloader, Item};
use crate::error::{AppError, Result};
use crate::fsx;
use crate::game::Game;
use crate::hash::{Checksum, VerifiedCache};
use crate::manifest::{Manifest, ModEntry};
use crate::mods::{ModState, Mods};
use crate::packs::Packs;
use crate::paths::Paths;

pub const API: &str = "https://api.modrinth.com/v2";
const GAME: &str = "1.8.9";
const PAGE: u32 = 20;
/// Mods for the 1.8.9 loader Gooseify uses. Forge and Legacy Fabric mods name the game's code differently.
const LOADER: &str = "ornithe";
/// Mods that can't share the game with one that Gooseify needs.
const CLASHES: [(&str, &str); 1] = [(
    "lpiIRiAZ",
    "It brings its own LWJGL, and Gooseify already runs on another one",
)];
/// No real mod needs this many others.
const MOST_FILES: usize = 24;

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum Kind {
    Mod,
    Resourcepack,
}

#[derive(Debug, Clone, Copy, Serialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum Standing {
    /// It can be added.
    New,
    Installed,
    /// Gooseify comes with it.
    Included,
}

#[derive(Debug, Clone, Serialize)]
pub struct Project {
    pub id: String,
    pub slug: String,
    pub name: String,
    pub description: String,
    pub author: String,
    pub downloads: u64,
    pub icon: Option<String>,
    pub url: String,
    pub standing: Standing,
}

#[derive(Debug, Serialize)]
pub struct Found {
    pub total: u32,
    pub items: Vec<Project>,
}

#[derive(Debug, Deserialize)]
pub struct Search {
    pub kind: Kind,
    #[serde(default)]
    pub query: String,
    /// One of Modrinth's categories, such as `16x` or `combat`.
    #[serde(default)]
    pub category: Option<String>,
    #[serde(default)]
    pub offset: u32,
}

#[derive(Deserialize)]
struct Hits {
    hits: Vec<Hit>,
    total_hits: u32,
}

#[derive(Deserialize)]
struct Hit {
    project_id: String,
    slug: Option<String>,
    title: String,
    #[serde(default)]
    description: String,
    #[serde(default)]
    author: String,
    #[serde(default)]
    downloads: u64,
    icon_url: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
struct Version {
    project_id: String,
    version_number: String,
    version_type: String,
    files: Vec<File>,
    #[serde(default)]
    dependencies: Vec<Dependency>,
}

#[derive(Debug, Clone, Deserialize)]
struct File {
    hashes: Hashes,
    url: String,
    filename: String,
    #[serde(default)]
    primary: bool,
    size: u64,
}

#[derive(Debug, Clone, Deserialize)]
struct Hashes {
    sha512: String,
}

#[derive(Debug, Clone, Deserialize)]
struct Dependency {
    project_id: Option<String>,
    version_id: Option<String>,
    dependency_type: String,
}

/// Where the files that came from Modrinth belong, by their name in the mods or packs folder.
#[derive(Debug, Default, Serialize, Deserialize)]
pub struct Origins {
    #[serde(default)]
    mods: BTreeMap<String, Origin>,
    #[serde(default)]
    packs: BTreeMap<String, Origin>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
struct Origin {
    project: String,
    version: String,
}

impl Origins {
    pub fn load(paths: &Paths) -> Self {
        fsx::read_json_or_default(&paths.origins())
    }

    /// Projects whose files are still there, with or without the mods that are off. Those keep their name, plus
    /// `.disabled`.
    fn projects(&self, paths: &Paths, kind: Kind, with_off: bool) -> BTreeSet<String> {
        let (files, folder) = match kind {
            Kind::Mod => (&self.mods, paths.mods()),
            Kind::Resourcepack => (&self.packs, paths.packs()),
        };
        let there = |name: &str| {
            let off = || folder.join(format!("{name}.disabled")).exists();
            folder.join(name).exists() || (with_off && off())
        };
        files
            .iter()
            .filter(|(name, _)| there(name))
            .map(|(_, origin)| origin.project.clone())
            .collect()
    }

    pub fn record(paths: &Paths, kind: Kind, added: &[(String, Fetched)]) -> Result<()> {
        let mut origins = Self::load(paths);
        for (name, file) in added {
            let origin = Origin {
                project: file.project.clone(),
                version: file.version.clone(),
            };
            match kind {
                Kind::Mod => origins.mods.insert(name.clone(), origin),
                Kind::Resourcepack => origins.packs.insert(name.clone(), origin),
            };
        }
        fsx::write_json(&paths.origins(), &origins)
    }
}

/// The Modrinth projects of mods Gooseify comes with, from their download addresses.
fn included<'a>(mods: impl Iterator<Item = &'a ModEntry>) -> BTreeSet<String> {
    let project = |url: &str| {
        let rest = url.strip_prefix("https://cdn.modrinth.com/data/")?;
        rest.split('/').next().map(str::to_owned)
    };
    mods.filter_map(|m| project(m.url.as_deref()?)).collect()
}

/// A downloaded file, not in the game yet.
#[derive(Debug, Clone)]
pub struct Fetched {
    pub path: PathBuf,
    pub name: String,
    project: String,
    version: String,
    /// The one that was asked for, not something it needs.
    pub main: bool,
    /// Made for no game version in particular, or so its page says.
    any_game: bool,
}

pub struct Modrinth<'a> {
    pub http: &'a reqwest::Client,
    pub api: &'a str,
    pub paths: &'a Paths,
    pub manifest: &'a Manifest,
}

impl Modrinth<'_> {
    async fn get<T: serde::de::DeserializeOwned>(
        &self,
        path: &str,
        query: &[(&str, String)],
    ) -> Result<T> {
        let url = format!("{}/{path}", self.api);
        let response = self.http.get(url).query(query).send().await?;
        if response.status() == reqwest::StatusCode::TOO_MANY_REQUESTS {
            return Err(AppError::download(
                "Modrinth is limiting requests from here. Try again in a minute",
            ));
        }
        Ok(response.error_for_status()?.json().await?)
    }

    pub async fn search(&self, search: &Search) -> Result<Found> {
        let mut facets = vec![vec![format!("versions:{GAME}")]];
        match search.kind {
            Kind::Mod => facets.extend([
                vec!["project_type:mod".into()],
                vec![format!("categories:{LOADER}")],
                vec!["client_side:required".into(), "client_side:optional".into()],
            ]),
            Kind::Resourcepack => facets.push(vec!["project_type:resourcepack".into()]),
        }
        if let Some(category) = &search.category {
            facets.push(vec![format!("categories:{category}")]);
        }
        let text = search.query.trim();
        let order = if text.is_empty() {
            "downloads"
        } else {
            "relevance"
        };
        let query = [
            ("query", text.to_owned()),
            ("facets", serde_json::to_string(&facets)?),
            ("index", order.into()),
            ("offset", search.offset.to_string()),
            ("limit", PAGE.to_string()),
        ];
        let hits: Hits = self.get("search", &query).await?;
        let here = Origins::load(self.paths).projects(self.paths, search.kind, true);
        let ours = included(self.manifest.mods.iter());
        let page = match search.kind {
            Kind::Mod => "mod",
            Kind::Resourcepack => "resourcepack",
        };
        let project = |hit: Hit| {
            let standing = match () {
                () if ours.contains(&hit.project_id) => Standing::Included,
                () if here.contains(&hit.project_id) => Standing::Installed,
                () => Standing::New,
            };
            let slug = hit.slug.unwrap_or_else(|| hit.project_id.clone());
            Project {
                url: format!("https://modrinth.com/{page}/{slug}"),
                id: hit.project_id,
                name: hit.title,
                description: hit.description,
                author: hit.author,
                downloads: hit.downloads,
                icon: hit
                    .icon_url
                    .filter(|u| u.starts_with("https://cdn.modrinth.com/")),
                slug,
                standing,
            }
        };
        Ok(Found {
            total: hits.total_hits,
            items: hits.hits.into_iter().map(project).collect(),
        })
    }

    async fn versions(
        &self,
        project: &str,
        game: Option<&str>,
        loader: &str,
    ) -> Result<Vec<Version>> {
        let mut query = vec![("loaders", serde_json::to_string(&[loader])?)];
        if let Some(game) = game {
            query.push(("game_versions", serde_json::to_string(&[game])?));
        }
        self.get(&format!("project/{}/version", plain_id(project)?), &query)
            .await
    }

    /// The newest finished version, or the newest of any sort. The list comes newest first.
    async fn newest(&self, project: &str, kind: Kind, main: bool) -> Result<(Version, bool)> {
        // Libraries such as Kotlin's are published for Fabric, without naming old versions of the game.
        let tries: &[(Option<&str>, &str)] = match (kind, main) {
            (Kind::Resourcepack, _) => &[(Some(GAME), "minecraft")],
            (Kind::Mod, true) => &[(Some(GAME), LOADER)],
            (Kind::Mod, false) => &[
                (Some(GAME), LOADER),
                (Some(GAME), "fabric"),
                (None, "fabric"),
            ],
        };
        for (game, loader) in tries {
            let found = self.versions(project, *game, loader).await?;
            let release = found.iter().find(|v| v.version_type == "release");
            if let Some(version) = release.or(found.first()) {
                return Ok((version.clone(), game.is_none()));
            }
        }
        Err(AppError::unknown(
            if main {
                "It can't be added"
            } else {
                "It needs another mod that can't be added"
            },
            "There's no file for 1.8.9 on its page",
        ))
    }

    /// Downloads a project and everything it needs that isn't here yet, the main file first. What is here but off
    /// comes too, so that the files say which mods have to be switched on.
    pub async fn fetch(
        &self,
        kind: Kind,
        id: &str,
        downloader: &Downloader<'_>,
        progress: &(dyn Fn(u64, u64) + Sync),
    ) -> Result<Vec<Fetched>> {
        if included(self.manifest.mods.iter()).contains(id) {
            return Err(AppError::unknown(
                "Gooseify comes with that one",
                "It's on the list of installed mods",
            ));
        }
        let state = ModState::load(self.paths);
        let mut seen = included(self.manifest.mods.iter().filter(|m| state.enabled(m)));
        seen.extend(Origins::load(self.paths).projects(self.paths, kind, false));
        seen.remove(id);
        let mut queue = VecDeque::from([(id.to_owned(), None::<String>, true)]);
        let mut wanted: Vec<(Item, Fetched)> = Vec::new();
        while let Some((project, version, main)) = queue.pop_front() {
            if !seen.insert(project.clone()) {
                continue;
            }
            if let Some((_, reason)) = CLASHES.iter().find(|(clash, _)| *clash == project) {
                return Err(AppError::unknown("It can't be added", *reason));
            }
            if wanted.len() == MOST_FILES {
                return Err(AppError::unknown(
                    "It can't be added",
                    "It needs too many other mods",
                ));
            }
            let (version, any_game) = match version {
                Some(v) => (
                    self.get(&format!("version/{}", plain_id(&v)?), &[]).await?,
                    true,
                ),
                None => self.newest(&project, kind, main).await?,
            };
            for needed in &version.dependencies {
                if needed.dependency_type != "required" || kind != Kind::Mod {
                    continue;
                }
                if let Some(project) = &needed.project_id {
                    queue.push_back((project.clone(), needed.version_id.clone(), false));
                }
            }
            wanted.push(self.item(kind, version, main, any_game)?);
        }
        let items: Vec<Item> = wanted.iter().map(|(item, _)| item.clone()).collect();
        let total = items.iter().map(|i| i.size).sum();
        downloader
            .fetch_all(&items, &|done| progress(done, total))
            .await?;
        Ok(wanted.into_iter().map(|(_, file)| file).collect())
    }

    fn item(
        &self,
        kind: Kind,
        version: Version,
        main: bool,
        any_game: bool,
    ) -> Result<(Item, Fetched)> {
        let ending = match kind {
            Kind::Mod => ".jar",
            Kind::Resourcepack => ".zip",
        };
        let usable = |f: &&File| f.filename.to_ascii_lowercase().ends_with(ending);
        let mut files = version.files.iter().filter(usable);
        let first = files.clone().next();
        let file = files.find(|f| f.primary).or(first).ok_or_else(|| {
            AppError::unknown("It can't be added", format!("It has no {ending} file"))
        })?;
        let name = fsx::plain_name(&file.filename);
        let path = self
            .paths
            .cache()
            .join("modrinth")
            .join(plain_id(&version.project_id)?)
            .join(&name);
        let item = Item {
            url: file.url.clone(),
            mirror: None,
            path: path.clone(),
            checksum: Checksum::Sha512(file.hashes.sha512.clone()),
            size: file.size,
            optional: false,
        };
        let fetched = Fetched {
            path,
            name,
            project: version.project_id,
            version: version.version_number,
            main,
            any_game,
        };
        Ok((item, fetched))
    }

    /// The downloads are copies once they're in the game's folder.
    pub fn tidy(&self) {
        let _ = std::fs::remove_dir_all(self.paths.cache().join("modrinth"));
    }
}

#[derive(Debug, Serialize)]
pub struct Added {
    /// With what it needed.
    pub files: usize,
    /// It's in use the next time the game starts.
    pub on: bool,
    /// Mods it needs that were here but off, and are on now.
    pub woken: Vec<String>,
}

/// Downloads one thing from Modrinth into the game. One at a time, so two never want the same file.
pub async fn add(
    game: &Arc<Game>,
    kind: Kind,
    id: &str,
    progress: &(dyn Fn(u64, u64) + Sync),
) -> Result<Added> {
    static ONE: tokio::sync::Mutex<()> = tokio::sync::Mutex::const_new(());
    let _one = ONE.lock().await;
    let manifest = game.manifest()?;
    let modrinth = Modrinth {
        http: &game.http,
        api: API,
        paths: &game.paths,
        manifest: &manifest,
    };
    let checked = VerifiedCache::load(game.paths.cache().join("modrinth-checked.json"));
    let downloader = Downloader {
        http: &game.http,
        cache: &checked,
        backoff: Duration::from_millis(500),
    };
    let result = match modrinth.fetch(kind, id, &downloader, progress).await {
        Ok(files) => {
            let game = game.clone();
            tokio::task::spawn_blocking(move || put_in(&game, kind, files))
                .await
                .unwrap_or_else(|e| Err(AppError::unknown("It couldn't be added", e.to_string())))
        }
        Err(error) => Err(error),
    };
    modrinth.tidy();
    result
}

fn put_in(game: &Game, kind: Kind, files: Vec<Fetched>) -> Result<Added> {
    let manifest = game.manifest()?;
    if kind == Kind::Mod {
        let mods = Mods {
            paths: &game.paths,
            manifest: &manifest,
            platform: game.platform,
        };
        let (added, woken) = mods.add_fetched(files)?;
        Origins::record(&game.paths, kind, &added)?;
        return Ok(Added {
            files: added.len(),
            on: true,
            woken,
        });
    }
    let packs = Packs {
        paths: &game.paths,
        manifest: &manifest,
    };
    let sources: Vec<PathBuf> = files.iter().map(|f| f.path.clone()).collect();
    let names = packs.add(&sources)?;
    // The game writes its own list when it ends, so while it's open the player switches the pack on there.
    let on = !game.busy();
    for name in names.iter().filter(|_| on) {
        packs.set_enabled(name, true)?;
    }
    let added: Vec<_> = names.into_iter().zip(files).collect();
    Origins::record(&game.paths, kind, &added)?;
    Ok(Added {
        files: added.len(),
        on,
        woken: Vec::new(),
    })
}

/// Modrinth's ids and short names are plain; anything else could change what an address means.
fn plain_id(text: &str) -> Result<&str> {
    let plain = |c: char| c.is_ascii_alphanumeric() || "-_.!@$()`+,\"'".contains(c);
    if !text.is_empty()
        && text.len() <= 64
        && text != "."
        && text != ".."
        && text.chars().all(plain)
    {
        return Ok(text);
    }
    Err(AppError::download("Modrinth sent something unexpected"))
}

/// Refuses a library that was only found by not asking for 1.8.9.
pub fn fits(file: &Fetched) -> Result<()> {
    if file.any_game && !file.main && wants_other_game(&file.path) {
        return Err(AppError::unknown(
            "It can't be added",
            format!("It needs {}, which isn't made for 1.8.9", file.name),
        ));
    }
    Ok(())
}

/// Whether a mod asks for a game newer than 1.8.9. An upper limit alone is fine.
fn wants_other_game(path: &Path) -> bool {
    let Ok(Some(json)) = read(path, "fabric.mod.json") else {
        return false;
    };
    let text = String::from_utf8_lossy(&json).replace(char::is_control, " ");
    let value: Value = serde_json::from_str(&text).unwrap_or_default();
    let wanted = value["depends"]["minecraft"].to_string();
    let least = |part: &str| -> Option<Vec<u32>> {
        let version = part.trim_start_matches(|c: char| !c.is_ascii_digit());
        let numbers: Vec<u32> = version
            .split(['.', '-'])
            .map_while(|n| n.parse().ok())
            .collect();
        (!part.contains('<') && !numbers.is_empty()).then_some(numbers)
    };
    let mut least = wanted
        .split([' ', '"', ',', '[', ']'])
        .filter_map(least)
        .peekable();
    least.peek().is_some() && least.all(|version| version > vec![1, 8, 9])
}

fn read(path: &Path, name: &str) -> Result<Option<Vec<u8>>> {
    let mut zip = zip::ZipArchive::new(std::fs::File::open(path)?)
        .map_err(|_| AppError::download("It isn't a jar file"))?;
    let Ok(entry) = zip.by_name(name) else {
        return Ok(None);
    };
    let mut data = Vec::new();
    entry.take(1 << 20).read_to_end(&mut data)?;
    Ok(Some(data))
}

/// Ornithe has had two sets of names for the game's code, and Gooseify uses the second. A mod built with the
/// first only works if it never names the game's code.
pub fn names_match(path: &Path) -> Result<bool> {
    const CODE: &[u8] = b"net/minecraft/unmapped/";
    let manifest = read(path, "META-INF/MANIFEST.MF")?.unwrap_or_default();
    let manifest = String::from_utf8_lossy(&manifest);
    let generation = manifest
        .lines()
        .find_map(|l| l.strip_prefix("Calamus-Generation:"));
    if generation.is_none_or(|g| g.trim() == "2") {
        return Ok(true);
    }
    let mut zip = zip::ZipArchive::new(std::fs::File::open(path)?)
        .map_err(|_| AppError::download("It isn't a jar file"))?;
    for index in 0..zip.len() {
        let Ok(entry) = zip.by_index(index) else {
            continue;
        };
        if !entry.name().is_ok_and(|n| n.ends_with(".class")) {
            continue;
        }
        let mut data = Vec::new();
        entry.take(4 << 20).read_to_end(&mut data)?;
        if data.windows(CODE.len()).any(|w| w == CODE) {
            return Ok(false);
        }
    }
    Ok(true)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::hash::to_hex;
    use crate::manifest::SHIPPED;
    use serde_json::json;
    use sha2::{Digest, Sha512};
    use std::io::Write;
    use wiremock::matchers::{path, query_param, query_param_is_missing};
    use wiremock::{Mock, MockServer, ResponseTemplate};

    fn jar(entries: &[(&str, &str)]) -> Vec<u8> {
        let mut writer = zip::ZipWriter::new(std::io::Cursor::new(Vec::new()));
        for (name, text) in entries {
            writer
                .start_file(*name, zip::write::SimpleFileOptions::default())
                .unwrap();
            writer.write_all(text.as_bytes()).unwrap();
        }
        writer.finish().unwrap().into_inner()
    }

    async fn file(server: &MockServer, name: &str, data: Vec<u8>) -> Value {
        let hash = to_hex(&Sha512::digest(&data));
        let size = data.len();
        Mock::given(path(format!("/files/{name}")))
            .respond_with(ResponseTemplate::new(200).set_body_bytes(data))
            .mount(server)
            .await;
        json!({"hashes": {"sha512": hash}, "url": format!("{}/files/{name}", server.uri()),
               "filename": name, "primary": true, "size": size})
    }

    fn version(project: &str, kind: &str, file: &Value, needs: &[(&str, &str)]) -> Value {
        let needs: Vec<_> = needs
            .iter()
            .map(|(id, how)| json!({"project_id": id, "version_id": null, "dependency_type": how}))
            .collect();
        json!({"project_id": project, "version_number": "1", "version_type": kind,
               "files": [file], "dependencies": needs})
    }

    struct World {
        _dir: tempfile::TempDir,
        paths: Paths,
        manifest: Manifest,
        server: MockServer,
        http: reqwest::Client,
        cache: VerifiedCache,
    }

    impl World {
        async fn new() -> Self {
            let dir = tempfile::tempdir().unwrap();
            let paths = Paths::new(dir.path().join("data"));
            Self {
                cache: VerifiedCache::load(dir.path().join("verified.json")),
                paths,
                manifest: Manifest::parse(SHIPPED.as_bytes()).unwrap(),
                server: MockServer::start().await,
                http: reqwest::Client::new(),
                _dir: dir,
            }
        }

        async fn fetch(&self, kind: Kind, id: &str) -> Result<Vec<Fetched>> {
            let api = self.server.uri();
            let modrinth = Modrinth {
                http: &self.http,
                api: &api,
                paths: &self.paths,
                manifest: &self.manifest,
            };
            let downloader = Downloader {
                http: &self.http,
                cache: &self.cache,
                backoff: Duration::from_millis(1),
            };
            modrinth.fetch(kind, id, &downloader, &|_, _| {}).await
        }

        async fn versions(&self, project: &str, body: Value) {
            Mock::given(path(format!("/project/{project}/version")))
                .respond_with(ResponseTemplate::new(200).set_body_json(body))
                .mount(&self.server)
                .await;
        }
    }

    #[tokio::test]
    async fn a_mod_comes_with_what_it_needs_and_nothing_gooseify_has() {
        let world = World::new().await;
        let main = file(&world.server, "main.jar", jar(&[("a", "main")])).await;
        let beta = file(&world.server, "beta.jar", jar(&[("a", "beta")])).await;
        let library = file(
            &world.server,
            "kotlin.jar",
            jar(&[("fabric.mod.json", "{}")]),
        )
        .await;
        // AibBIVmj isn't ours, EHGtwpJv is OSL, which is.
        let needs = [
            ("LIB", "required"),
            ("EHGtwpJv", "required"),
            ("MAYBE", "optional"),
        ];
        world
            .versions(
                "MAIN",
                json!([
                    version("MAIN", "beta", &beta, &[]),
                    version("MAIN", "release", &main, &needs)
                ]),
            )
            .await;
        // Only there when no version of the game is asked for, like Kotlin's.
        Mock::given(path("/project/LIB/version"))
            .and(query_param("loaders", "[\"fabric\"]"))
            .and(query_param_is_missing("game_versions"))
            .respond_with(ResponseTemplate::new(200).set_body_json(json!([version(
                "LIB",
                "release",
                &library,
                &[("MAIN", "required")]
            )])))
            .mount(&world.server)
            .await;
        world.versions("LIB", json!([])).await;

        let files = world.fetch(Kind::Mod, "MAIN").await.unwrap();
        let names: Vec<_> = files.iter().map(|f| (f.name.as_str(), f.main)).collect();
        assert_eq!(names, [("main.jar", true), ("kotlin.jar", false)]);
        assert!(files.iter().all(|f| f.path.exists() && fits(f).is_ok()));

        let ours = world.fetch(Kind::Mod, "wx17t6U9").await.unwrap_err();
        assert!(ours.title.contains("comes with"));
        assert!(world.fetch(Kind::Mod, "lpiIRiAZ").await.is_err(), "clashes");
        assert!(world.fetch(Kind::Mod, "../user").await.is_err());
    }

    #[tokio::test]
    async fn a_needed_mod_that_is_off_is_switched_on() {
        let world = World::new().await;
        let named = |id: &str| {
            jar(&[(
                "fabric.mod.json",
                &format!("{{\"id\":\"{id}\",\"name\":\"{id}\"}}"),
            )])
        };
        let lens = file(&world.server, "lens.jar", named("lens")).await;
        let argentum = file(&world.server, "argentum.jar", named("argentum")).await;
        let main = file(&world.server, "main.jar", named("main")).await;
        // QRMV06RW is Argentum, which Gooseify comes with and the player can switch off.
        let needs = [("LENS", "required"), ("QRMV06RW", "required")];
        for (project, file, needs) in [
            ("LENS", &lens, &[][..]),
            ("QRMV06RW", &argentum, &[]),
            ("MAIN", &main, &needs),
        ] {
            let body = json!([version(project, "release", file, needs)]);
            world.versions(project, body).await;
        }
        let mods = Mods {
            paths: &world.paths,
            manifest: &world.manifest,
            platform: crate::platform::Platform::WindowsX64,
        };
        let add = async |id: &str| {
            let files = world.fetch(Kind::Mod, id).await.unwrap();
            let (added, woken) = mods.add_fetched(files).unwrap();
            Origins::record(&world.paths, Kind::Mod, &added).unwrap();
            (added.len(), woken)
        };
        assert_eq!(add("LENS").await, (1, vec![]));
        mods.set_enabled("user:lens", false).unwrap();
        mods.set_enabled("argentum", false).unwrap();

        let (added, woken) = add("MAIN").await;
        assert_eq!((added, woken.len()), (1, 2));
        let on = |id: &str| mods.list().unwrap().iter().any(|m| m.id == id && m.enabled);
        assert!(on("user:main") && on("user:lens") && on("argentum"));
        assert!(!world.paths.mods().join("argentum.jar").exists());

        // What is on already isn't downloaded again.
        mods.set_enabled("user:main", false).unwrap();
        assert_eq!(world.fetch(Kind::Mod, "MAIN").await.unwrap().len(), 1);
    }

    #[tokio::test]
    async fn a_changed_file_and_a_wrong_library_are_refused() {
        let world = World::new().await;
        let mut changed = file(&world.server, "x.zip", jar(&[("pack.mcmeta", "{}")])).await;
        changed["hashes"]["sha512"] = "00".into();
        world
            .versions("PACK", json!([version("PACK", "release", &changed, &[])]))
            .await;
        assert!(world.fetch(Kind::Resourcepack, "PACK").await.is_err());

        let dir = tempfile::tempdir().unwrap();
        let fetched = |entries: &[(&str, &str)], any_game: bool| {
            let path = dir.path().join("a.jar");
            std::fs::write(&path, jar(entries)).unwrap();
            let (name, project, version) = ("a.jar".into(), "P".into(), "1".into());
            Fetched {
                path,
                name,
                project,
                version,
                main: false,
                any_game,
            }
        };
        let newer = [("fabric.mod.json", r#"{"depends":{"minecraft":">=1.21"}}"#)];
        assert!(fits(&fetched(&newer, true)).is_err());
        let either = [(
            "fabric.mod.json",
            r#"{"depends":{"minecraft":">=1.7 <=1.21.8"}}"#,
        )];
        assert!(fits(&fetched(&either, true)).is_ok());
        let below = [("fabric.mod.json", r#"{"depends":{"minecraft":["<1.13"]}}"#)];
        assert!(fits(&fetched(&below, true)).is_ok());
        let named = |entries: &[(&str, &str)]| names_match(&fetched(entries, false).path).unwrap();
        let old_names = ("META-INF/MANIFEST.MF", "Calamus-Generation: 1\r\n");
        let code = ("a.class", "xnet/minecraft/unmapped/C_1");
        assert!(!named(&[old_names, code]));
        assert!(named(&[old_names, ("a.class", "java/lang")]));
        assert!(named(&[
            ("META-INF/MANIFEST.MF", "Calamus-Generation: 2"),
            code
        ]));
    }

    #[tokio::test]
    async fn results_say_what_is_already_here() {
        let world = World::new().await;
        let hit = |id: &str, icon: &str| json!({"project_id": id, "slug": id, "title": id, "icon_url": icon});
        let good = "https://cdn.modrinth.com/data/a.png";
        Mock::given(path("/search"))
            .and(query_param("index", "relevance"))
            .respond_with(ResponseTemplate::new(200).set_body_json(json!({
                "total_hits": 41, "hits": [hit("wx17t6U9", good), hit("HERE", "http://x/y.png"), hit("GONE", good)]})))
            .mount(&world.server)
            .await;
        std::fs::create_dir_all(world.paths.mods()).unwrap();
        std::fs::write(world.paths.mods().join("here.jar.disabled"), "").unwrap();
        let from = |project: &str| Fetched {
            path: PathBuf::new(),
            name: String::new(),
            project: project.into(),
            version: "1".into(),
            main: true,
            any_game: false,
        };
        let added = [
            ("here.jar".to_owned(), from("HERE")),
            ("gone.jar".to_owned(), from("GONE")),
        ];
        Origins::record(&world.paths, Kind::Mod, &added).unwrap();

        let api = world.server.uri();
        let modrinth = Modrinth {
            http: &world.http,
            api: &api,
            paths: &world.paths,
            manifest: &world.manifest,
        };
        let search: Search =
            serde_json::from_value(json!({"kind": "mod", "query": " zoom "})).unwrap();
        let found = modrinth.search(&search).await.unwrap();
        assert_eq!(found.total, 41);
        let standing: Vec<_> = found
            .items
            .iter()
            .map(|p| (p.standing, p.icon.is_some()))
            .collect();
        assert_eq!(
            standing,
            [
                (Standing::Included, true),
                (Standing::Installed, false),
                (Standing::New, true)
            ]
        );
    }
}
