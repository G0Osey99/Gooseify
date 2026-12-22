use std::sync::Mutex;

use serde_json::json;
use wiremock::{Mock, MockServer, ResponseTemplate};

use super::*;
use crate::auth::store::{MemoryStore, TokenStore};
use crate::auth::{Account, Endpoints};
use crate::manifest::SHIPPED;

#[derive(Default)]
struct Recorder(Mutex<Vec<Phase>>);

impl Host for Recorder {
    fn state(&self, state: &GameState) {
        self.0.lock().unwrap().push(state.phase);
    }
    fn log(&self, _: &[LogLine]) {}
}

/// A game whose sign-in service never answers, so `play` waits until it's stopped.
async fn waiting_game(dir: &std::path::Path, server: &MockServer) -> Arc<Game> {
    Mock::given(wiremock::matchers::any())
        .respond_with(ResponseTemplate::new(200).set_delay(Duration::from_secs(600)))
        .mount(server)
        .await;
    let paths = Paths::new(dir.into());
    let account = Account {
        uuid: "u".into(),
        name: "Goose".into(),
        active: true,
        expired: false,
    };
    fsx::write_json(&paths.accounts(), &[account]).unwrap();
    let store = Arc::new(MemoryStore::default());
    store.set("u", "refresh").unwrap();
    let endpoints = Endpoints {
        token: server.uri(),
        ..Endpoints::default()
    };
    let http = reqwest::Client::new();
    let auth = Auth::new(paths.clone(), http.clone(), store, endpoints, "app".into());
    Game::new(
        paths,
        http,
        auth,
        Source::default(),
        Arc::new(Recorder::default()),
    )
    .unwrap()
}

#[tokio::test]
async fn stopping_before_the_game_runs_returns_to_idle() {
    let (dir, server) = (tempfile::tempdir().unwrap(), MockServer::start().await);
    let game = waiting_game(dir.path(), &server).await;
    let playing = tokio::spawn({
        let game = game.clone();
        async move { game.play(None).await }
    });
    while !game.busy() {
        tokio::task::yield_now().await;
    }
    assert_eq!(game.play(None).await.unwrap_err().code, "busy");
    game.stop();
    playing.await.unwrap().unwrap();
    let state = game.state();
    assert_eq!((state.phase, state.error), (Phase::Idle, None));
    assert!(!game.busy());
}

#[tokio::test]
async fn with_updates_off_the_installed_version_stays_but_the_newest_is_reported() {
    let (dir, server) = (tempfile::tempdir().unwrap(), MockServer::start().await);
    let game = waiting_game(dir.path(), &server).await;
    let mut settings = Settings::load(&game.paths);
    settings.auto_update = false;
    settings.save(&game.paths).unwrap();

    let shipped = game.wanted_manifest(&settings).await.unwrap();
    assert_eq!(shipped.gooseify_version(), game.state().latest_version);

    let mut old: serde_json::Value = serde_json::from_str(SHIPPED).unwrap();
    old["mods"][0]["version"] = json!("0.0.1");
    fsx::write_json(&dir.path().join(INSTALLED_MANIFEST), &old).unwrap();
    let wanted = game.wanted_manifest(&settings).await.unwrap();
    assert_eq!(wanted.gooseify_version().as_deref(), Some("0.0.1"));
    assert_eq!(
        game.manifest().unwrap().gooseify_version().as_deref(),
        Some("0.0.1")
    );
    assert_eq!(game.state().latest_version, shipped.gooseify_version());

    settings.auto_update = true;
    let wanted = game.wanted_manifest(&settings).await.unwrap();
    assert_eq!(wanted.gooseify_version(), shipped.gooseify_version());
}
