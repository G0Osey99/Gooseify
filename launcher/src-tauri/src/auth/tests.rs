use serde_json::json;
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use wiremock::matchers::{body_string_contains, path};
use wiremock::{Mock, MockServer, ResponseTemplate};

use super::store::MemoryStore;
use super::*;

async fn answer(server: &MockServer, at: &str, status: u16, body: serde_json::Value) {
    Mock::given(path(at))
        .respond_with(ResponseTemplate::new(status).set_body_json(body))
        .mount(server)
        .await;
}

async fn services(xsts: (u16, serde_json::Value), profile: u16) -> MockServer {
    let server = MockServer::start().await;
    let xbl = json!({"Token": "xbl", "DisplayClaims": {"xui": [{"uhs": "hash"}]}});
    answer(&server, "/xbox", 200, xbl).await;
    answer(&server, "/xsts", xsts.0, xsts.1).await;
    answer(
        &server,
        "/mc/authentication/login_with_xbox",
        200,
        json!({"access_token": "mc-token", "expires_in": 86400}),
    )
    .await;
    answer(
        &server,
        "/mc/entitlements/mcstore",
        200,
        json!({"items": []}),
    )
    .await;
    answer(
        &server,
        "/mc/minecraft/profile",
        profile,
        json!({"id": "abc", "name": "Goose"}),
    )
    .await;
    server
}

fn good_xsts() -> (u16, serde_json::Value) {
    (
        200,
        json!({"Token": "xsts", "DisplayClaims": {"xui": [{"uhs": "hash"}]}}),
    )
}

fn auth(server: &MockServer, dir: &std::path::Path, client_id: &str) -> Auth {
    let at = |p: &str| format!("{}{p}", server.uri());
    let endpoints = Endpoints {
        authorize: at("/authorize"),
        token: at("/token"),
        xbox: at("/xbox"),
        xsts: at("/xsts"),
        minecraft: at("/mc"),
    };
    Auth::new(
        Paths::new(dir.into()),
        reqwest::Client::new(),
        Arc::new(MemoryStore::default()),
        endpoints,
        client_id.into(),
    )
}

/// Plays the browser: follows the redirect with the given state, or the real one.
fn browser(forged: Option<&'static str>) -> impl Fn(&str) -> Result<()> {
    move |address: &str| {
        let url = url::Url::parse(address).unwrap();
        let get = |k: &str| {
            url.query_pairs()
                .find(|(n, _)| n == k)
                .unwrap()
                .1
                .into_owned()
        };
        assert_eq!(get("code_challenge_method"), "S256");
        let port: u16 = get("redirect_uri")
            .rsplit(':')
            .next()
            .unwrap()
            .parse()
            .unwrap();
        let states = forged.into_iter().map(str::to_owned).chain([get("state")]);
        let requests: Vec<String> = states
            .map(|s| format!("GET /?code=c-{}&state={s} HTTP/1.1\r\n\r\n", s.len()))
            .collect();
        tokio::spawn(async move {
            for request in requests {
                let mut stream = tokio::net::TcpStream::connect(("127.0.0.1", port))
                    .await
                    .unwrap();
                stream.write_all(request.as_bytes()).await.unwrap();
                let mut reply = String::new();
                stream.read_to_string(&mut reply).await.unwrap();
            }
        });
        Ok(())
    }
}

#[tokio::test]
async fn signs_in_through_every_service_ignoring_a_forged_state() {
    let server = services(good_xsts(), 200).await;
    Mock::given(path("/token"))
        .and(body_string_contains("code_verifier="))
        .and(body_string_contains("code=c-43"))
        .respond_with(
            ResponseTemplate::new(200)
                .set_body_json(json!({"access_token": "ms", "refresh_token": "r1"})),
        )
        .expect(1)
        .mount(&server)
        .await;
    let dir = tempfile::tempdir().unwrap();
    let auth = auth(&server, dir.path(), "app");
    let account = auth.login(browser(Some("forged"))).await.unwrap();
    assert_eq!((account.name.as_str(), account.active), ("Goose", true));
    assert_eq!(auth.store.get("abc").unwrap().as_deref(), Some("r1"));
    let saved = std::fs::read_to_string(dir.path().join("accounts.json")).unwrap();
    assert!(!saved.contains("r1") && !saved.contains("mc-token"));
    assert_eq!(auth.session().await.unwrap().token, "mc-token");
    assert!(auth
        .remove("abc")
        .await
        .unwrap()
        .iter()
        .all(|a| a.uuid != "abc"));
    assert_eq!(auth.store.get("abc").unwrap(), None);
}

#[tokio::test]
async fn a_dead_refresh_token_marks_the_account_expired() {
    let server = services(good_xsts(), 200).await;
    answer(&server, "/token", 400, json!({"error": "invalid_grant"})).await;
    let dir = tempfile::tempdir().unwrap();
    let auth = auth(&server, dir.path(), "app");
    let goose = Account {
        uuid: "abc".into(),
        name: "Goose".into(),
        active: true,
        expired: false,
    };
    auth.change(|accounts| accounts.push(goose)).unwrap();
    auth.store.set("abc", "old").unwrap();
    assert_eq!(auth.session().await.unwrap_err().code, "auth-expired");
    assert!(auth.accounts()[0].expired);
}

#[tokio::test]
async fn refusals_are_explained() {
    let token = json!({"access_token": "ms", "refresh_token": "r"});
    let child = services((401, json!({"XErr": 2148916238u64})), 200).await;
    answer(&child, "/token", 200, token.clone()).await;
    let dir = tempfile::tempdir().unwrap();
    let error = auth(&child, dir.path(), "app")
        .login(browser(None))
        .await
        .unwrap_err();
    assert_eq!(error.title, "This is a child account");

    let none = services(good_xsts(), 404).await;
    answer(&none, "/token", 200, token).await;
    let error = auth(&none, dir.path(), "app")
        .login(browser(None))
        .await
        .unwrap_err();
    assert_eq!(error.code, "auth-no-game");
}

#[tokio::test]
async fn without_a_client_id_nothing_is_opened() {
    let server = MockServer::start().await;
    let dir = tempfile::tempdir().unwrap();
    let error = auth(&server, dir.path(), "")
        .login(|_| panic!("opened"))
        .await
        .unwrap_err();
    assert_eq!(error.code, "auth-not-configured");
}

#[test]
fn pkce_and_xbox_codes() {
    // RFC 7636, appendix B.
    assert_eq!(
        pkce_challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
        "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
    );
    assert!(chain::xsts_error(2148916233)
        .title
        .contains("no Xbox profile"));
    assert!(chain::xsts_error(2148916235).title.contains("country"));
    assert!(chain::xsts_error(1).title.contains("refused"));
}

#[tokio::test]
async fn cancelling_then_signing_in_again_works_at_once() {
    let server = services(good_xsts(), 200).await;
    answer(
        &server,
        "/token",
        200,
        json!({"access_token": "ms", "refresh_token": "r"}),
    )
    .await;
    let dir = tempfile::tempdir().unwrap();
    let auth = Arc::new(auth(&server, dir.path(), "app"));
    let (opened, mut first_port) = tokio::sync::mpsc::unbounded_channel();
    let first = tokio::spawn({
        let auth = auth.clone();
        async move {
            let report = move |address: &str| {
                let url = url::Url::parse(address).unwrap();
                let redirect = url
                    .query_pairs()
                    .find(|(n, _)| n == "redirect_uri")
                    .unwrap()
                    .1
                    .into_owned();
                opened.send(redirect).unwrap();
                Ok(())
            };
            auth.login(report).await
        }
    });
    let redirect = first_port.recv().await.unwrap();
    auth.cancel_login();
    let second = auth.login(browser(None)).await;
    assert_eq!(second.unwrap().name, "Goose");
    assert_eq!(first.await.unwrap().unwrap_err().code, "auth-cancelled");
    let port = redirect.rsplit(':').next().unwrap();
    assert!(tokio::net::TcpStream::connect(format!("127.0.0.1:{port}"))
        .await
        .is_err());
}

#[tokio::test]
async fn two_who_need_a_token_at_once_renew_it_once() {
    let server = services(good_xsts(), 200).await;
    let token = json!({"access_token": "ms", "refresh_token": "r2"});
    Mock::given(path("/token"))
        .respond_with(ResponseTemplate::new(200).set_body_json(token))
        .expect(1)
        .mount(&server)
        .await;
    let dir = tempfile::tempdir().unwrap();
    let auth = auth(&server, dir.path(), "app");
    let account = |uuid: &str, active| Account {
        uuid: uuid.into(),
        name: "Goose".into(),
        active,
        expired: false,
    };
    auth.change(|a| a.extend([account("abc", true), account("def", false)]))
        .unwrap();
    auth.store.set("abc", "r1").unwrap();
    let (play, skins) = tokio::join!(auth.session(), auth.session_for("abc"));
    assert_eq!(play.unwrap().token, "mc-token");
    let session = skins.unwrap();
    assert_eq!(session.token, "mc-token");
    assert!(auth.session_for("gone").await.is_err());
    // Asking for one account doesn't make it the active one.
    assert!(auth.session_for("def").await.is_err());
    assert_eq!(auth.session().await.unwrap().uuid, "abc");

    // Another token than the one that was turned down stays.
    auth.drop_token(&Session {
        token: "older".into(),
        ..session.clone()
    });
    assert!(lock(&auth.tokens).contains_key("abc"));
    auth.drop_token(&session);
    assert!(!lock(&auth.tokens).contains_key("abc"));
}

#[tokio::test]
async fn a_slow_renewal_holds_up_nobody_else_and_does_not_outlive_its_account() {
    let server = services(good_xsts(), 200).await;
    let token = json!({"access_token": "ms", "refresh_token": "r2"});
    let slow = ResponseTemplate::new(200).set_body_json(token);
    Mock::given(path("/token"))
        .respond_with(slow.set_delay(Duration::from_millis(600)))
        .mount(&server)
        .await;
    let dir = tempfile::tempdir().unwrap();
    let auth = auth(&server, dir.path(), "app");
    let account = |uuid: &str, active| Account {
        uuid: uuid.into(),
        name: "Goose".into(),
        active,
        expired: false,
    };
    auth.change(|a| a.extend([account("abc", false), account("def", true)]))
        .unwrap();
    auth.store.set("abc", "r1").unwrap();
    let until = Instant::now() + Duration::from_secs(60);
    lock(&auth.tokens).insert("def".into(), ("cached".into(), until));

    let others = async {
        tokio::time::sleep(Duration::from_millis(100)).await;
        let start = Instant::now();
        assert_eq!(auth.session().await.unwrap().token, "cached");
        assert_eq!(auth.remove("abc").await.unwrap().len(), 1);
        assert!(start.elapsed() < Duration::from_millis(300));
    };
    let (renewed, ()) = tokio::join!(auth.session_for("abc"), others);
    assert_eq!(renewed.unwrap_err().code, "auth-expired");
    assert_eq!(auth.store.get("abc").unwrap(), None);
    assert!(!lock(&auth.tokens).contains_key("abc"));
    assert_eq!(auth.accounts().len(), 1);
}
