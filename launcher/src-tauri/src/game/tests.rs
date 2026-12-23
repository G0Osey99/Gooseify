use std::sync::Mutex;

use serde_json::json;
use wiremock::{Mock, MockServer, ResponseTemplate};

use super::*;
use crate::auth::store::{MemoryStore, TokenStore};
use crate::auth::{Account, Endpoints};
use crate::hash::{to_hex, Checksum};
use crate::manifest::SHIPPED;

/// Keeps the warnings.
#[derive(Default)]
struct Recorder(Mutex<Vec<Warning>>);

impl Host for Recorder {
    fn state(&self, _: &GameState) {}
    fn log(&self, _: &[LogLine]) {}
    fn warning(&self, warning: &Warning) {
        self.0.lock().unwrap().push(warning.clone());
    }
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

fn hash(kind: fn(String) -> Checksum, data: &[u8]) -> String {
    let mut hasher = kind(String::new()).hasher();
    hasher.update(data);
    to_hex(&hasher.finalize())
}

/// Puts a file on the server and gives its `url`, `size` and hashes.
async fn serve(server: &MockServer, name: &str, data: &[u8]) -> serde_json::Value {
    Mock::given(wiremock::matchers::path(format!("/{name}")))
        .respond_with(ResponseTemplate::new(200).set_body_bytes(data))
        .mount(server)
        .await;
    json!({"url": format!("{}/{name}", server.uri()), "size": data.len(),
           "sha1": hash(Checksum::Sha1, data), "sha512": hash(Checksum::Sha512, data)})
}

/// A list with nothing but our mod and one it can do without.
async fn small_manifest(server: &MockServer, sequence: u64, mods: [&str; 2]) -> Manifest {
    let index = serve(server, "index.json", br#"{"objects":{}}"#).await;
    let client = serve(server, "client.jar", b"the game").await;
    let mut index = index.clone();
    index["id"] = json!("1.8");
    let version = json!({"minecraftArguments": "", "assetIndex": index, "libraries": [],
                         "downloads": {"client": client}});
    let mut list: serde_json::Value = serde_json::from_str(SHIPPED).unwrap();
    list["sequence"] = json!(sequence);
    list["minecraft"] = serve(server, "1.8.9.json", version.to_string().as_bytes()).await;
    list["minecraft"]["version"] = json!("1.8.9");
    // Its first address is always down.
    let mut library = serve(server, "library.jar", b"a library").await;
    library["mirror"] = library["url"].take();
    library["url"] = json!("http://127.0.0.1:1/library.jar");
    library["name"] = json!("a:library:1");
    library["path"] = json!("a/library.jar");
    list["loader"]["libraries"] = json!([library]);
    list["mods"].as_array_mut().unwrap().truncate(2);
    for (i, name) in mods.iter().enumerate() {
        let file = match name.starts_with("gone") {
            true => json!({"url": format!("{}/{name}", server.uri()), "size": 1, "sha512": "00"}),
            false => serve(server, name, name.as_bytes()).await,
        };
        let entry = list["mods"][i].as_object_mut().unwrap();
        entry.extend(file.as_object().unwrap().clone());
        entry.insert("version".into(), json!(name));
        entry.insert("file".into(), json!(format!("{name}.jar")));
        entry.insert("required".into(), json!(i == 0));
    }
    Manifest::parse(list.to_string().as_bytes()).unwrap()
}

#[tokio::test]
async fn what_works_stays_when_an_update_cannot_be_downloaded() {
    let (dir, server) = (tempfile::tempdir().unwrap(), MockServer::start().await);
    let paths = Paths::new(dir.path().into());
    let (http, host) = (reqwest::Client::new(), Arc::new(Recorder::default()));
    let store = Arc::new(MemoryStore::default());
    let ends = Endpoints::default();
    let auth = Auth::new(paths.clone(), http.clone(), store, ends, "app".into());
    let game = Game::new(paths.clone(), http, auth, Source::default(), host.clone()).unwrap();
    let warnings = || std::mem::take(&mut *host.0.lock().unwrap());
    let installed = |name: &str| paths.mods().join(format!("{name}.jar")).exists();

    let good = small_manifest(&server, 1, ["one", "speed"]).await;
    let build = good.java_for(game.platform).unwrap();
    let java = crate::java::runtime(&paths, build, game.platform);
    std::fs::create_dir_all(java.executable.parent().unwrap()).unwrap();
    std::fs::write(&java.executable, "").unwrap();
    std::fs::write(java.home.join(".complete"), &build.sha256).unwrap();

    // With nothing to go back to, a file the game needs is worth an error, and another is not.
    let bad = small_manifest(&server, 1, ["gone", "speed"]).await;
    let error = game.install_or_stay(&bad).await.err().unwrap();
    assert_eq!((error.code, warnings().len()), ("download", 0));
    let part = small_manifest(&server, 1, ["one", "gone-speed"]).await;
    let start = game.install_or_stay(&part).await.unwrap();
    assert_eq!(start.left_out, [part.mods[1].name.clone()]);
    assert_eq!(std::fs::read(&start.classpath[0]).unwrap(), b"a library");
    assert_eq!(warnings()[0].title, "Some mods didn't download");

    game.install_or_stay(&good).await.unwrap();
    assert!(warnings().is_empty() && installed("one") && installed("speed"));

    // Either file missing keeps the whole version that works.
    for mods in [["gone", "speed2"], ["two", "gone-speed"]] {
        let update = small_manifest(&server, 2, mods).await;
        let kept = game.install_or_stay(&update).await.unwrap();
        assert_eq!(kept.mod_version.as_deref(), Some("one"));
        assert!(installed("one") && installed("speed") && !installed("two"));
        assert_eq!(game.state().installed_version.as_deref(), Some("one"));
        assert_eq!(warnings()[0].title, "The update didn't download");
    }

    let update = small_manifest(&server, 3, ["two", "speed"]).await;
    game.install_or_stay(&update).await.unwrap();
    assert!(warnings().is_empty() && installed("two") && !installed("one"));
}
