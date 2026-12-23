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
pub mod manifest;
pub mod modrinth;
pub mod mods;
pub mod mojang;
pub mod news;
pub mod packs;
pub mod paths;
pub mod ping;
pub mod platform;
pub mod process;
pub mod settings;

use std::sync::Arc;
use std::time::Duration;

use tauri::webview::PageLoadEvent;
use tauri::{AppHandle, Emitter, Manager};

use crate::error::Result;
use crate::game::{Game, GameState, Host, Warning};
use crate::gamelog::LogLine;
use crate::paths::Paths;
use crate::settings::AfterLaunch;

/// Everything but the window, so tests and the `play` example run the same code.
pub fn build_game(paths: Paths, host: Arc<dyn Host>) -> Result<Arc<Game>> {
    let http = reqwest::Client::builder()
        .user_agent(concat!("gooseify-launcher/", env!("CARGO_PKG_VERSION")))
        .connect_timeout(Duration::from_secs(15))
        .read_timeout(Duration::from_secs(60))
        .build()?;
    let auth = auth::Auth::new(
        paths.clone(),
        http.clone(),
        Arc::new(auth::Keychain),
        auth::Endpoints::default(),
        auth::client_id(),
    );
    Game::new(paths, http, auth, channel::Source::default(), host)
}

fn show(app: &AppHandle) {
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

    // "Quit" hides until the game closes: leaving at once would lose the log and crash report.
    fn game_opened(&self, after: AfterLaunch) {
        if after != AfterLaunch::Keep {
            if let Some(window) = self.0.get_webview_window("main") {
                let _ = window.hide();
            }
        }
    }

    fn game_closed(&self, after: AfterLaunch, failed: bool) {
        match after {
            AfterLaunch::Quit if !failed => self.0.exit(0),
            AfterLaunch::Keep => {}
            _ => show(&self.0),
        }
    }
}

pub fn run() -> std::result::Result<(), Box<dyn std::error::Error>> {
    let app = tauri::Builder::default()
        .plugin(tauri_plugin_single_instance::init(|app, _, _| show(app)))
        .plugin(tauri_plugin_dialog::init())
        .plugin(tauri_plugin_updater::Builder::new().build())
        .setup(|app| {
            let host = Arc::new(Window(app.handle().clone()));
            app.manage(build_game(Paths::from_env()?, host)?);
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
