use std::sync::Mutex;

use tokio::io::AsyncReadExt;
use wiremock::matchers::{body_string_contains, path};
use wiremock::{Mock, MockServer, ResponseTemplate};

use super::*;
use crate::auth::store::{MemoryStore, TokenStore};
use crate::auth::{Account, Auth, Endpoints};
use crate::channel::Source;
use crate::fsx;
use crate::game::{GameState, Host};
use crate::gamelog::LogLine;
use crate::paths::Paths;

/// Counts how often the window heard of a change, and keeps the last list.
#[derive(Default)]
struct Window(Mutex<(usize, Vec<Account>)>);

impl Host for Window {
    fn state(&self, _: &GameState) {}
    fn log(&self, _: &[LogLine]) {}
    fn accounts(&self, accounts: &[Account]) {
        let mut heard = self.0.lock().unwrap();
        *heard = (heard.0 + 1, accounts.to_vec());
    }
}

struct Setup {
    _dir: tempfile::TempDir,
    _server: MockServer,
    game: Arc<Game>,
    window: Arc<Window>,
    port: u16,
    secret: String,
}

fn account(name: &str, active: bool) -> Account {
    Account {
        uuid: name.to_lowercase(),
        name: name.into(),
        active,
        expired: false,
    }
}

/// Goose plays, Duck is signed in too, and Swan's sign-in has run out.
async fn setup(browse: fn(&str) -> Result<()>) -> Setup {
    let (dir, server) = (tempfile::tempdir().unwrap(), MockServer::start().await);
    let answer = |at: &str, status: u16, body: Value| {
        Mock::given(path(at)).respond_with(ResponseTemplate::new(status).set_body_json(body))
    };
    let refresh = |token: &str, status: u16, body: Value| {
        Mock::given(path("/token"))
            .and(body_string_contains(format!("refresh_token={token}")))
            .respond_with(ResponseTemplate::new(status).set_body_json(body))
    };
    let xbox = json!({"Token": "x", "DisplayClaims": {"xui": [{"uhs": "h"}]}});
    let ms = json!({"access_token": "ms", "refresh_token": "duck-2"});
    for mock in [
        refresh("duck-1", 200, ms),
        refresh("swan-1", 400, json!({"error": "invalid_grant"})),
        answer("/xbox", 200, xbox.clone()),
        answer("/xsts", 200, xbox),
        answer(
            "/authentication/login_with_xbox",
            200,
            json!({"access_token": "duck-token", "expires_in": 86400}),
        ),
        answer("/entitlements/mcstore", 200, json!({"items": []})),
        answer(
            "/minecraft/profile",
            200,
            json!({"id": "duck", "name": "Duck"}),
        ),
    ] {
        mock.mount(&server).await;
    }
    let paths = Paths::new(dir.path().into());
    let accounts = [
        account("Goose", true),
        account("Duck", false),
        account("Swan", false),
    ];
    fsx::write_json(&paths.accounts(), &accounts).unwrap();
    let store = Arc::new(MemoryStore::default());
    store.set("duck", "duck-1").unwrap();
    store.set("swan", "swan-1").unwrap();
    let endpoints = Endpoints {
        token: format!("{}/token", server.uri()),
        xbox: format!("{}/xbox", server.uri()),
        xsts: format!("{}/xsts", server.uri()),
        minecraft: server.uri(),
        ..Endpoints::default()
    };
    let http = reqwest::Client::new();
    let auth = Auth::new(paths.clone(), http.clone(), store, endpoints, "app".into());
    let window = Arc::new(Window::default());
    let game = Game::new(paths, http, auth, Source::default(), window.clone()).unwrap();
    let link = Link::open().await.unwrap();
    let invitation = link.invitation().unwrap();
    let words: Vec<&str> = invitation.split_whitespace().collect();
    assert_eq!((words[0], words.len()), ("gooseify", 3));
    let (port, secret) = (words[1].parse().unwrap(), words[2].to_owned());
    tokio::spawn(link.serve(game.clone(), browse));
    Setup {
        _dir: dir,
        _server: server,
        game,
        window,
        port,
        secret,
    }
}

fn no_browser(_: &str) -> Result<()> {
    panic!("nothing here opens a browser")
}

impl Setup {
    async fn say(&self, line: String) -> TcpStream {
        let mut stream = TcpStream::connect(("127.0.0.1", self.port)).await.unwrap();
        stream.write_all(line.as_bytes()).await.unwrap();
        stream
    }

    async fn hear(mut stream: TcpStream) -> String {
        let mut reply = String::new();
        // One that's turned away may be cut off instead of closed.
        let _ = stream.read_to_string(&mut reply).await;
        reply
    }

    async fn ask(&self, mut what: Value) -> Value {
        what["secret"] = json!(self.secret);
        let reply = Self::hear(self.say(format!("{what}\n")).await).await;
        serde_json::from_str(&reply).unwrap()
    }

    fn active(&self) -> String {
        let accounts = self.game.auth.accounts();
        accounts.into_iter().find(|a| a.active).unwrap().name
    }
}

#[tokio::test]
async fn hands_over_the_account_that_was_asked_for() {
    let setup = setup(no_browser).await;
    let all = setup.ask(json!({"do": "list"})).await;
    assert_eq!(all["accounts"].as_array().unwrap().len(), 3);
    assert!(all.get("session").is_none() && all.get("error").is_none());
    assert_eq!(setup.window.0.lock().unwrap().0, 0);

    let reply = setup.ask(json!({"do": "use", "uuid": "duck"})).await;
    let session = json!({"name": "Duck", "uuid": "duck", "token": "duck-token"});
    assert_eq!(reply["session"], session);
    assert_eq!(setup.active(), "Duck");
    let heard = setup.window.0.lock().unwrap().clone();
    assert_eq!((heard.0, heard.1[1].active), (1, true));
}

#[tokio::test]
async fn an_account_that_ran_out_doesnt_replace_the_one_in_use() {
    let setup = setup(no_browser).await;
    let reply = setup.ask(json!({"do": "use", "uuid": "swan"})).await;
    assert_eq!(reply["error"]["code"], "auth-expired");
    assert!(reply.get("session").is_none());
    assert_eq!(reply["accounts"][2]["expired"], true);
    assert_eq!(setup.active(), "Goose");
}

#[tokio::test]
async fn a_removed_account_is_gone_from_the_launcher_too() {
    let setup = setup(no_browser).await;
    let reply = setup.ask(json!({"do": "remove", "uuid": "goose"})).await;
    assert_eq!(reply["accounts"].as_array().unwrap().len(), 2);
    assert_eq!(setup.active(), "Duck");
    let reply = setup.ask(json!({"do": "use", "uuid": "goose"})).await;
    assert_eq!(reply["error"]["code"], "auth-expired");
}

#[tokio::test]
async fn others_learn_nothing() {
    let setup = setup(no_browser).await;
    let secret = &setup.secret;
    for line in [
        r#"{"secret":"guess","do":"use","uuid":"duck"}"#.to_owned() + "\n",
        r#"{"do":"list"}"#.to_owned() + "\n",
        format!(r#"{{"secret":"{secret}","do":"tokens"}}"#) + "\n",
        "GET / HTTP/1.1\r\n\r\n".to_owned(),
        "x".repeat(4096) + "\n",
    ] {
        assert_eq!(Setup::hear(setup.say(line).await).await, "");
    }
    assert_eq!(setup.active(), "Goose");
}

static OPENED: Mutex<Option<String>> = Mutex::new(None);

#[tokio::test]
async fn hanging_up_ends_a_sign_in() {
    let setup = setup(|url| {
        *OPENED.lock().unwrap() = Some(url.to_owned());
        Ok(())
    })
    .await;
    let waiting = setup
        .say(format!(r#"{{"secret":"{}","do":"add"}}"#, setup.secret) + "\n")
        .await;
    let opened = loop {
        if let Some(url) = OPENED.lock().unwrap().take() {
            break url;
        }
        tokio::time::sleep(Duration::from_millis(5)).await;
    };
    let url = url::Url::parse(&opened).unwrap();
    let back = url
        .query_pairs()
        .find(|(k, _)| k == "redirect_uri")
        .unwrap();
    let port: u16 = back.1.rsplit(':').next().unwrap().parse().unwrap();
    assert!(TcpStream::connect(("127.0.0.1", port)).await.is_ok());
    drop(waiting);
    let gone = async {
        while TcpStream::connect(("127.0.0.1", port)).await.is_ok() {
            tokio::time::sleep(Duration::from_millis(5)).await;
        }
    };
    tokio::time::timeout(PATIENCE, gone).await.unwrap();
    assert_eq!(setup.active(), "Goose");
}
