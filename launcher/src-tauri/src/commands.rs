//! One function per entry in `ipc.ts`.

use std::future::Future;
use std::path::PathBuf;
use std::sync::Arc;
use std::time::Duration;

use serde::{Deserialize, Serialize};
use serde_json::Value;
use tauri::{AppHandle, Emitter, State};
use tauri_plugin_updater::{Update, UpdaterExt};
use tokio::sync::watch;

use crate::auth::Account;
use crate::channel::{self, Source};
use crate::crash::Summary;
use crate::error::{blocking, AppError, Result};
use crate::game::{Game, GameState};
use crate::gamelog::LogLine;
use crate::import::{self, ImportChoice, ImportSource, Roots};
use crate::modrinth::{self, Added, Found, Kind, Modrinth, Search};
use crate::mods::{Mod, Mods};
use crate::news::{self, NewsItem};
use crate::packs::{Pack, Packs};
use crate::ping::{self, ServerStatus};
use crate::settings::{total_memory_mb, Settings};
use crate::skins::{Library, Look, Model, Outfit, Saved, Skins};

type App<'a> = State<'a, Arc<Game>>;
type Wardrobe<'a> = State<'a, Arc<Skins>>;

/// How long a launcher update may go without anything arriving. The updater itself would wait forever.
const PATIENCE: Duration = Duration::from_secs(60);

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AppInfo {
    version: String,
    os: &'static str,
    arch: &'static str,
    total_memory_mb: u32,
}

#[tauri::command]
pub fn app_info(app: AppHandle) -> AppInfo {
    AppInfo {
        version: app.package_info().version.to_string(),
        os: std::env::consts::OS,
        arch: std::env::consts::ARCH,
        total_memory_mb: total_memory_mb(),
    }
}

#[tauri::command]
pub fn accounts_list(game: App) -> Vec<Account> {
    game.auth.accounts()
}

fn open_in_system(target: impl AsRef<std::ffi::OsStr>) -> Result<()> {
    open::that_detached(target)
        .map_err(|e| AppError::unknown("It couldn't be opened", format!("{e}. Open it by hand")))
}

pub(crate) fn browse(url: &str) -> Result<()> {
    open_in_system(url)
}

#[tauri::command]
pub async fn account_login(game: App<'_>) -> Result<Account> {
    game.auth.login(browse).await
}

#[tauri::command]
pub fn account_login_cancel(game: App) {
    game.auth.cancel_login();
}

#[tauri::command]
pub fn account_select(game: App, uuid: String) -> Result<Vec<Account>> {
    game.auth.select(&uuid)
}

#[tauri::command]
pub async fn account_remove(game: App<'_>, uuid: String) -> Result<Vec<Account>> {
    game.auth.remove(&uuid).await
}

#[tauri::command]
pub fn game_state(game: App) -> GameState {
    game.state()
}

#[tauri::command]
pub async fn game_play(game: App<'_>, server: Option<String>) -> Result<()> {
    game.inner().play(server).await
}

#[tauri::command]
pub fn game_stop(game: App) {
    game.stop();
}

#[tauri::command]
pub async fn game_repair(game: App<'_>) -> Result<()> {
    game.repair().await
}

#[tauri::command]
pub fn game_log(game: App) -> Vec<LogLine> {
    game.log_lines()
}

#[tauri::command]
pub fn settings_get(game: App) -> Settings {
    Settings::load(&game.paths)
}

#[tauri::command]
pub fn settings_set(game: App, patch: Value) -> Result<Settings> {
    let next = Settings::load(&game.paths).patched(&patch, total_memory_mb())?;
    next.save(&game.paths)?;
    Ok(next)
}

/// Runs a change to the mods off the async runtime, then lists them.
async fn with_mods(
    game: Arc<Game>,
    change: impl FnOnce(&Mods) -> Result<()> + Send + 'static,
) -> Result<Vec<Mod>> {
    blocking(move || {
        let manifest = game.manifest()?;
        let mods = Mods {
            paths: &game.paths,
            manifest: &manifest,
            platform: game.platform,
        };
        change(&mods)?;
        mods.list()
    })
    .await
}

#[tauri::command]
pub async fn mods_list(game: App<'_>) -> Result<Vec<Mod>> {
    with_mods(game.inner().clone(), |_| Ok(())).await
}

#[tauri::command]
pub async fn mod_set_enabled(game: App<'_>, id: String, enabled: bool) -> Result<Vec<Mod>> {
    with_mods(game.inner().clone(), move |m| m.set_enabled(&id, enabled)).await
}

#[tauri::command]
pub async fn mods_add(game: App<'_>, paths: Vec<PathBuf>) -> Result<Vec<Mod>> {
    with_mods(game.inner().clone(), move |m| m.add(&paths)).await
}

#[tauri::command]
pub async fn mod_remove(game: App<'_>, id: String) -> Result<Vec<Mod>> {
    with_mods(game.inner().clone(), move |m| m.remove(&id)).await
}

/// Runs a change to the resource packs off the async runtime, then lists them.
async fn with_packs(
    game: Arc<Game>,
    change: impl FnOnce(&Packs) -> Result<()> + Send + 'static,
) -> Result<Vec<Pack>> {
    blocking(move || {
        let packs = Packs {
            paths: &game.paths,
            manifest: &game.manifest()?,
        };
        change(&packs)?;
        packs.list()
    })
    .await
}

#[tauri::command]
pub async fn packs_list(game: App<'_>) -> Result<Vec<Pack>> {
    with_packs(game.inner().clone(), |_| Ok(())).await
}

#[tauri::command]
pub async fn pack_set_enabled(game: App<'_>, id: String, enabled: bool) -> Result<Vec<Pack>> {
    if game.busy() {
        return Err(AppError::new(
            "busy",
            "The game is open",
            "Change it there under Options, Resource Packs, or close the game first",
        ));
    }
    with_packs(game.inner().clone(), move |p| p.set_enabled(&id, enabled)).await
}

#[tauri::command]
pub async fn packs_add(game: App<'_>, paths: Vec<PathBuf>) -> Result<Vec<Pack>> {
    with_packs(game.inner().clone(), move |p| p.add(&paths).map(drop)).await
}

#[tauri::command]
pub async fn pack_remove(game: App<'_>, id: String) -> Result<Vec<Pack>> {
    with_packs(game.inner().clone(), move |p| p.remove(&id)).await
}

/// Runs a change to the saved skins off the async runtime, then lists them.
async fn with_skins(
    skins: Arc<Skins>,
    change: impl FnOnce(&Library) -> Result<()> + Send + 'static,
) -> Result<Vec<Saved>> {
    blocking(move || {
        change(&skins.library)?;
        Ok(skins.library.list())
    })
    .await
}

#[tauri::command]
pub async fn skins_list(skins: Wardrobe<'_>) -> Result<Vec<Saved>> {
    with_skins(skins.inner().clone(), |_| Ok(())).await
}

#[derive(Serialize)]
pub struct AddedSkins {
    ids: Vec<String>,
    /// How many weren't there before.
    added: usize,
    skins: Vec<Saved>,
}

#[tauri::command]
pub async fn skins_add(skins: Wardrobe<'_>, paths: Vec<PathBuf>) -> Result<AddedSkins> {
    let skins = skins.inner().clone();
    blocking(move || {
        let before = skins.library.list().len();
        let ids = skins.library.add(&paths)?;
        let skins = skins.library.list();
        Ok(AddedSkins {
            ids,
            added: skins.len().saturating_sub(before),
            skins,
        })
    })
    .await
}

#[tauri::command]
pub async fn skin_rename(skins: Wardrobe<'_>, id: String, name: String) -> Result<Vec<Saved>> {
    with_skins(skins.inner().clone(), move |l| l.rename(&id, &name)).await
}

#[tauri::command]
pub async fn skin_set_model(skins: Wardrobe<'_>, id: String, model: Model) -> Result<Vec<Saved>> {
    with_skins(skins.inner().clone(), move |l| l.set_model(&id, model)).await
}

#[tauri::command]
pub async fn skin_remove(skins: Wardrobe<'_>, id: String) -> Result<Vec<Saved>> {
    let bin = |path: &std::path::Path| {
        trash::delete(path).map_err(|e| {
            AppError::new(
                "disk",
                "The skin couldn't be moved to the bin",
                format!("{e}. Close other programs that use the file, then try again"),
            )
        })
    };
    with_skins(skins.inner().clone(), move |l| l.remove(&id, bin)).await
}

#[tauri::command]
pub async fn look_get(game: App<'_>, skins: Wardrobe<'_>, uuid: String) -> Result<Look> {
    skins.look(&game.auth, &uuid).await
}

#[tauri::command]
pub async fn look_save(game: App<'_>, skins: Wardrobe<'_>, uuid: String) -> Result<Outfit> {
    skins.save_worn(&game.auth, &uuid).await
}

#[tauri::command]
pub async fn skin_wear(
    game: App<'_>,
    skins: Wardrobe<'_>,
    uuid: String,
    id: String,
) -> Result<Outfit> {
    skins.wear(&game.auth, &uuid, &id).await
}

#[tauri::command]
pub async fn skin_take_off(game: App<'_>, skins: Wardrobe<'_>, uuid: String) -> Result<Outfit> {
    skins.take_off(&game.auth, &uuid).await
}

#[tauri::command]
pub async fn cape_wear(
    game: App<'_>,
    skins: Wardrobe<'_>,
    uuid: String,
    id: Option<String>,
) -> Result<Look> {
    skins.wear_cape(&game.auth, &uuid, id.as_deref()).await
}

#[tauri::command]
pub async fn browse_search(game: App<'_>, search: Search) -> Result<Found> {
    let modrinth = Modrinth {
        http: &game.http,
        api: modrinth::API,
        paths: &game.paths,
        manifest: &game.manifest()?,
    };
    modrinth.search(&search).await
}

#[derive(Clone, Serialize)]
struct AddProgress {
    id: String,
    done: u64,
    total: u64,
}

#[tauri::command]
pub async fn browse_add(app: AppHandle, game: App<'_>, kind: Kind, id: String) -> Result<Added> {
    let progress = |done, total| {
        let id = id.clone();
        let _ = app.emit("add-progress", AddProgress { id, done, total });
    };
    modrinth::add(game.inner(), kind, &id, &progress).await
}

#[derive(Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum Folder {
    Game,
    Mods,
    Resourcepacks,
    Screenshots,
    Logs,
}

#[tauri::command]
pub fn open_folder(game: App, folder: Folder) -> Result<()> {
    let path = match folder {
        Folder::Game => game.paths.game(),
        Folder::Mods => game.paths.mods(),
        Folder::Resourcepacks => game.paths.packs(),
        Folder::Screenshots => game.paths.game().join("screenshots"),
        Folder::Logs => game.paths.logs(),
    };
    std::fs::create_dir_all(&path)?;
    open_in_system(path)
}

/// Only web pages over HTTPS, never a file or another program's scheme.
fn web_address(text: &str) -> Result<String> {
    url::Url::parse(text)
        .ok()
        .filter(|u| u.scheme() == "https" && u.host_str().is_some())
        .map(String::from)
        .ok_or_else(|| {
            AppError::unknown("That link wasn't opened", "Only https links can be opened")
        })
}

#[tauri::command]
pub fn open_url(url: String) -> Result<()> {
    open_in_system(web_address(&url)?)
}

#[tauri::command]
pub async fn import_sources() -> Result<Vec<ImportSource>> {
    blocking(|| Ok(import::sources(&Roots::system()?))).await
}

#[tauri::command]
pub async fn import_from(game: App<'_>, id: String, choice: ImportChoice) -> Result<()> {
    if game.busy() {
        return Err(AppError::busy());
    }
    let paths = game.paths.clone();
    blocking(move || import::import(&Roots::system()?, &paths, &id, choice)).await
}

#[tauri::command]
pub async fn server_status(address: String) -> Result<ServerStatus> {
    ping::status(&address).await
}

#[tauri::command]
pub async fn news(game: App<'_>) -> Result<Vec<NewsItem>> {
    let cache = game.paths.cache().join("news.json");
    let channel = Settings::load(&game.paths).channel;
    Ok(news::news(&game.http, news::RELEASES, &cache, channel).await)
}

#[tauri::command]
pub fn crash_last(game: App) -> Option<Summary> {
    game.last_crash()
}

#[tauri::command]
pub async fn crash_report(game: App<'_>) -> Result<String> {
    let game = game.inner().clone();
    blocking(move || game.crash_report()).await
}

#[derive(Serialize)]
pub struct LauncherUpdate {
    version: String,
    notes: String,
}

fn update_failed(error: tauri_plugin_updater::Error) -> AppError {
    AppError::download(format!(
        "The launcher update failed: {error}. Try again later"
    ))
}

/// The channel decides where to look. A failure there is an error here, not "no update".
async fn find_update(app: &AppHandle, game: &Game) -> Result<Option<Update>> {
    let source = Source::default();
    if source.public_key.is_empty() {
        return Ok(None);
    }
    let channel = Settings::load(&game.paths).channel;
    let list = channel::asset(&game.http, &source, channel, "latest.json").await?;
    let list = url::Url::parse(&list)
        .map_err(|e| AppError::unknown("The update list has a bad address", e.to_string()))?;
    let updater = app
        .updater_builder()
        .pubkey(source.public_key)
        .timeout(PATIENCE)
        .endpoints(vec![list])
        .and_then(tauri_plugin_updater::UpdaterBuilder::build)
        .map_err(update_failed)?;
    let mut update = updater.check().await.map_err(update_failed)?;
    if let Some(update) = &mut update {
        // It would limit the whole download, however well that goes. `attended` watches it instead.
        update.timeout = None;
    }
    Ok(update)
}

/// Runs a download until it's done, the player stops it, or nothing has `arrived` for as long as `patience`.
/// Gives nothing when it was stopped.
async fn attended<T>(
    download: impl Future<Output = Result<T>>,
    mut arrived: watch::Receiver<u64>,
    mut stop: watch::Receiver<bool>,
    patience: Duration,
) -> Result<Option<T>> {
    let silence = async {
        while matches!(
            tokio::time::timeout(patience, arrived.changed()).await,
            Ok(Ok(()))
        ) {}
    };
    tokio::select! {
        done = download => done.map(Some),
        _ = stop.wait_for(|stop| *stop) => Ok(None),
        () = silence => Err(AppError::download(
            "The launcher update stopped arriving. Try it again under Settings, Updates",
        )),
    }
}

#[tauri::command]
pub async fn update_check(app: AppHandle, game: App<'_>) -> Result<Option<LauncherUpdate>> {
    Ok(find_update(&app, &game).await?.map(|u| LauncherUpdate {
        version: u.version,
        notes: u.body.unwrap_or_default(),
    }))
}

#[derive(Clone, Serialize)]
struct UpdateProgress {
    done: u64,
    total: u64,
}

#[tauri::command]
pub async fn update_install(app: AppHandle, game: App<'_>) -> Result<()> {
    // Installing ends this program, so nothing may start before it's done.
    let hold = game.hold()?;
    // Kept here to the end: `attended` takes a dropped sender for silence.
    let (arrived, heard) = watch::channel(0);
    let download = async {
        let Some(update) = find_update(&app, &game).await? else {
            return Ok(None);
        };
        let progress = |chunk: usize, total: Option<u64>| {
            arrived.send_modify(|done| *done += chunk as u64);
            let done = *arrived.borrow();
            let total = total.unwrap_or(done);
            let _ = app.emit("update-progress", UpdateProgress { done, total });
        };
        let file = update.download(progress, || {}).await;
        Ok(Some((update, file.map_err(update_failed)?)))
    };
    let ready = attended(download, heard, hold.stop.clone(), PATIENCE).await?;
    let Some((update, file)) = ready.flatten() else {
        return Ok(());
    };
    update.install(file).map_err(|error| {
        AppError::unknown(
            "The launcher update couldn't be installed",
            format!("{error}. Download it from the website instead"),
        )
    })?;
    app.restart()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn an_update_is_given_up_when_nothing_arrives_but_not_when_it_is_slow() {
        const SHORT: Duration = Duration::from_millis(200);
        let (arrived, heard) = watch::channel(0);
        let (stopping, stop) = watch::channel(false);
        let never = std::future::pending::<Result<()>>;

        let slow = async {
            for _ in 0..6 {
                tokio::time::sleep(SHORT / 4).await;
                arrived.send_modify(|done| *done += 1);
            }
            Ok("all of it")
        };
        let done = attended(slow, heard.clone(), stop.clone(), SHORT).await;
        assert_eq!(done, Ok(Some("all of it")));

        let stalled = attended(never(), heard.clone(), stop.clone(), SHORT).await;
        assert_eq!(stalled.unwrap_err().code, "download");

        stopping.send(true).unwrap();
        let stopped = attended(never(), heard, stop, Duration::from_secs(60)).await;
        assert_eq!(stopped, Ok(None));
    }

    #[test]
    fn only_https_links_are_opened() {
        assert!(web_address("https://modrinth.com/mod/pylon").is_ok());
        for bad in [
            "http://a.com",
            "file:///etc",
            "javascript:alert(1)",
            "minecraft://x",
            "nonsense",
        ] {
            assert!(web_address(bad).is_err(), "{bad}");
        }
    }
}
