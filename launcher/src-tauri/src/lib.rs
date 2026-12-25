//! The Gooseify launcher's backend. The interface talks to it as `launcher/src/lib/ipc.ts` describes.

pub mod archive;
pub mod args;
pub mod auth;
pub mod channel;
mod commands;
pub mod crash;
pub mod download;
pub mod ending;
pub mod error;
pub mod fsx;
pub mod game;
pub mod gamelog;
pub mod hash;
pub mod import;
pub mod install;
pub mod java;
mod link;
pub mod manifest;
pub mod modrinth;
pub mod mods;
pub mod mojang;
pub mod news;
pub mod options;
pub mod packs;
pub mod paths;
pub mod ping;
pub mod platform;
pub mod process;
pub mod settings;
pub mod skins;

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use std::time::Duration;

use tauri::webview::PageLoadEvent;
use tauri::{AppHandle, Emitter, Manager, WindowEvent};

use crate::auth::Account;
use crate::error::Result;
use crate::game::{Game, GameState, Host, Phase, Warning};
use crate::gamelog::LogLine;
use crate::paths::Paths;
use crate::settings::AfterLaunch;
use crate::skins::Skins;

fn http() -> reqwest::ClientBuilder {
    reqwest::Client::builder()
        .user_agent(concat!("gooseify-launcher/", env!("CARGO_PKG_VERSION")))
        .connect_timeout(Duration::from_secs(15))
        .read_timeout(Duration::from_secs(60))
}

/// Everything but the window, so tests and the `play` example run the same code.
pub fn build_game(paths: Paths, host: Arc<dyn Host>) -> Result<Arc<Game>> {
    let http = http().build()?;
    let auth = auth::Auth::new(
        paths.clone(),
        http.clone(),
        Arc::new(auth::Keychain),
        auth::Endpoints::default(),
        auth::client_id(),
    );
    Game::new(paths, http, auth, channel::Source::default(), host)
}

/// The window was closed while the game was open. The game still needs the launcher, so that leaves with it.
#[derive(Default)]
struct Leaving(AtomicBool);

fn show(app: &AppHandle) {
    app.state::<Leaving>().0.store(false, Ordering::Relaxed);
    if let Some(window) = app.get_webview_window("main") {
        let _ = window.show();
        let _ = window.unminimize();
        let _ = window.set_focus();
    }
}

struct Window(AppHandle);

impl Host for Window {
    fn state(&self, state: &GameState) {
        let _ = self.0.emit("game-state", state);
    }

    fn log(&self, lines: &[LogLine]) {
        let _ = self.0.emit("game-log", lines);
    }

    fn warning(&self, warning: &Warning) {
        let _ = self.0.emit("game-warning", warning);
    }

    fn accounts(&self, accounts: &[Account]) {
        let _ = self.0.emit("accounts", accounts);
    }

    // "Quit" hides until the game closes: leaving at once would lose the log and crash report.
    fn game_opened(&self, after: AfterLaunch) {
        if after != AfterLaunch::Keep {
            if let Some(window) = self.0.get_webview_window("main") {
                let _ = window.hide();
            }
        }
    }

    fn game_closed(&self, after: AfterLaunch, failed: bool) {
        let leaving = self.0.state::<Leaving>().0.load(Ordering::Relaxed);
        if !failed && (leaving || after == AfterLaunch::Quit) {
            self.0.exit(0);
        } else if leaving || after != AfterLaunch::Keep {
            show(&self.0);
        }
    }
}

pub fn run() -> std::result::Result<(), Box<dyn std::error::Error>> {
    let app = tauri::Builder::default()
        .plugin(tauri_plugin_single_instance::init(|app, _, _| show(app)))
        .plugin(tauri_plugin_dialog::init())
        .plugin(tauri_plugin_updater::Builder::new().build())
        .manage(Leaving::default())
        .setup(|app| {
            let host = Arc::new(Window(app.handle().clone()));
            let paths = Paths::from_env()?;
            app.manage(Arc::new(Skins::new(&paths, http())?));
            app.manage(build_game(paths, host)?);
            // Shown even if the page never reports that it loaded.
            let handle = app.handle().clone();
            tauri::async_runtime::spawn(async move {
                tokio::time::sleep(Duration::from_secs(5)).await;
                if let Some(window) = handle.get_webview_window("main") {
                    if !window.is_visible().unwrap_or(true) && !handle.state::<Arc<Game>>().busy() {
                        show(&handle);
                    }
                }
            });
            Ok(())
        })
        .on_window_event(|window, event| {
            if let WindowEvent::CloseRequested { api, .. } = event {
                let app = window.app_handle();
                let phase = app.state::<Arc<Game>>().state().phase;
                if matches!(phase, Phase::Launching | Phase::Running) && window.hide().is_ok() {
                    app.state::<Leaving>().0.store(true, Ordering::Relaxed);
                    api.prevent_close();
                }
            }
        })
        .on_page_load(|webview, payload| {
            if payload.event() == PageLoadEvent::Finished {
                show(webview.app_handle());
            }
        })
        .invoke_handler(tauri::generate_handler![
            commands::app_info,
            commands::accounts_list,
            commands::account_login,
            commands::account_login_cancel,
            commands::account_select,
            commands::account_remove,
            commands::game_state,
            commands::game_play,
            commands::game_stop,
            commands::game_repair,
            commands::game_log,
            commands::settings_get,
            commands::settings_set,
            commands::mods_list,
            commands::mod_set_enabled,
            commands::mods_add,
            commands::mod_remove,
            commands::packs_list,
            commands::pack_set_enabled,
            commands::packs_add,
            commands::pack_remove,
            commands::skins_list,
            commands::skins_add,
            commands::skin_rename,
            commands::skin_set_model,
            commands::skin_remove,
            commands::look_get,
            commands::look_save,
            commands::skin_wear,
            commands::skin_take_off,
            commands::cape_wear,
            commands::browse_search,
            commands::browse_add,
            commands::open_folder,
            commands::open_url,
            commands::import_sources,
            commands::import_from,
            commands::server_status,
            commands::news,
            commands::crash_last,
            commands::crash_report,
            commands::update_check,
            commands::update_install,
        ])
        .build(tauri::generate_context!())?;
    app.run(|_app, _event| {
        #[cfg(target_os = "macos")]
        if let tauri::RunEvent::Reopen { .. } = _event {
            show(_app);
        }
    });
    Ok(())
}
