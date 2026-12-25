use std::path::PathBuf;

use serde_json::Value;
use wiremock::matchers::{method, path, path_regex};
use wiremock::{Match, Mock, MockServer, Request, Respond, ResponseTemplate};

use super::image::tests::{painted, SOLID};
use super::*;
use crate::auth::{store::MemoryStore, Account, Endpoints, TokenStore};
use crate::fsx;

const GOOSE: &str = "abc";
const TOKEN: &str = "secret-game-token";
/// What the account wears at first, as Mojang names it, and what an upload becomes.
const OLD: &str = "01d5";
const NEW: &str = "4e55";

/// The state of a pretend skin service.
struct Shop {
    skin: Option<(&'static str, &'static str)>,
    cape: Option<String>,
    /// What it answers to changes instead of making them.
    refuses: Option<ResponseTemplate>,
}

/// Changes what it's told to change, and answers with the profile as Mojang does.
#[derive(Clone)]
struct Mojang(Arc<Mutex<Shop>>);

fn profile(shop: &Shop) -> Value {
    let address = |name: &str| format!("http://textures.minecraft.net/texture/{name}");
    let cape = |id: &str, name: &str, at: String| {
        let state = if shop.cape.as_deref() == Some(id) {
            "ACTIVE"
        } else {
            "INACTIVE"
        };
        json!({"id": id, "state": state, "url": at, "alias": name})
    };
    let mut skins = vec![
        json!({"id": "s0", "state": "INACTIVE", "url": address("dead"), "variant": "CLASSIC"}),
    ];
    if let Some((name, variant)) = shop.skin {
        skins
            .push(json!({"id": "s1", "state": "ACTIVE", "url": address(name), "variant": variant}));
    }
    json!({"id": GOOSE, "name": "Goose", "skins": skins, "capes": [
        cape("c1", "Migrator", address("ca9e")),
        cape("c2", "Elsewhere", "https://example.com/texture/ca9e".into()),
    ]})
}

impl Respond for Mojang {
    fn respond(&self, request: &Request) -> ResponseTemplate {
        let mut shop = lock(&self.0);
        let verb = request.method.as_str();
        if let Some(answer) = shop.refuses.clone().filter(|_| verb != "GET") {
            return answer;
        }
        let body = String::from_utf8_lossy(&request.body);
        match (verb, request.url.path()) {
            ("POST", _) => {
                let slim = body.contains("\r\n\r\nslim\r\n");
                shop.skin = Some((NEW, if slim { "SLIM" } else { "CLASSIC" }));
            }
            ("DELETE", at) if at.contains("/skins/") => shop.skin = Some((OLD, "CLASSIC")),
            ("DELETE", _) => shop.cape = None,
            ("PUT", _) => {
                let wish: Value = serde_json::from_slice(&request.body).unwrap();
                shop.cape = Some(wish["capeId"].as_str().unwrap().to_owned());
            }
            _ => {}
        }
        ResponseTemplate::new(200).set_body_json(profile(&shop))
    }
}

struct SignedIn;

impl Match for SignedIn {
    fn matches(&self, request: &Request) -> bool {
        let sent = request.headers.get("authorization");
        sent.is_some_and(|v| v.as_bytes() == format!("Bearer {TOKEN}").as_bytes())
    }
}

struct World {
    dir: tempfile::TempDir,
    server: MockServer,
    shop: Arc<Mutex<Shop>>,
    auth: Auth,
    skins: Skins,
}

async fn answer(server: &MockServer, at: &str, body: Value) {
    Mock::given(path(at))
        .respond_with(ResponseTemplate::new(200).set_body_json(body))
        .mount(server)
        .await;
}

/// An account that's signed in, at a skin service on this computer.
async fn world() -> World {
    let server = MockServer::start().await;
    let xbox = json!({"Token": "x", "DisplayClaims": {"xui": [{"uhs": "hash"}]}});
    answer(&server, "/xbox", xbox).await;
    let microsoft = json!({"access_token": "ms", "refresh_token": "secret-refresh-token"});
    answer(&server, "/token", microsoft).await;
    let minecraft = json!({"access_token": TOKEN, "expires_in": 86400});
    answer(&server, "/authentication/login_with_xbox", minecraft).await;
    answer(&server, "/entitlements/mcstore", json!({"items": []})).await;

    let shop = Arc::new(Mutex::new(Shop {
        skin: Some((OLD, "SLIM")),
        cape: Some("c1".into()),
        refuses: None,
    }));
    Mock::given(path_regex("^/minecraft/profile"))
        .and(SignedIn)
        .respond_with(Mojang(shop.clone()))
        .mount(&server)
        .await;
    for (name, height) in [(OLD, 64), ("ca9e", 32)] {
        let picture = painted(64, height, [1, 2, 3, 255], &[]);
        Mock::given(method("GET"))
            .and(path(format!("/texture/{name}")))
            .respond_with(ResponseTemplate::new(200).set_body_bytes(picture))
            .mount(&server)
            .await;
    }

    let dir = tempfile::tempdir().unwrap();
    let paths = Paths::new(dir.path().join("data"));
    let account = Account {
        uuid: GOOSE.into(),
        name: "Goose".into(),
        active: true,
        expired: false,
    };
    fsx::write_json(&paths.accounts(), &[account]).unwrap();
    let store = Arc::new(MemoryStore::default());
    store.set(GOOSE, "secret-refresh-token").unwrap();
    let at = |p: &str| format!("{}{p}", server.uri());
    let endpoints = Endpoints {
        authorize: at("/authorize"),
        token: at("/token"),
        xbox: at("/xbox"),
        xsts: at("/xbox"),
        minecraft: server.uri(),
    };
    let auth = Auth::new(paths.clone(), Client::new(), store, endpoints, "app".into());
    let mut skins = Skins::new(&paths, crate::http()).unwrap();
    skins.api = server.uri();
    skins.textures = server.uri();
    World {
        dir,
        server,
        shop,
        auth,
        skins,
    }
}

impl World {
    fn file(&self, name: &str) -> PathBuf {
        let file = self.dir.path().join(name);
        std::fs::write(&file, painted(64, 64, SOLID, &[((54, 20, 2, 12), [0; 4])])).unwrap();
        file
    }

    fn add(&self, name: &str) -> String {
        self.skins
            .library
            .add(&[self.file(name)])
            .unwrap()
            .remove(0)
    }

    async fn asked(&self, verb: &str, about: &str) -> Vec<Request> {
        let all = self.server.received_requests().await.unwrap();
        all.into_iter()
            .filter(|r| r.method.as_str() == verb && r.url.path().starts_with(about))
            .collect()
    }

    async fn changes(&self) -> usize {
        let mut count = 0;
        for verb in ["POST", "PUT", "DELETE"] {
            count += self.asked(verb, "/minecraft").await.len();
        }
        count
    }
}

#[tokio::test]
async fn the_profile_says_what_is_worn() {
    let world = world().await;
    let look = world.skins.look(&world.auth, GOOSE).await.unwrap();
    let skin = look.skin.clone().unwrap();
    assert_eq!((skin.model, skin.saved), (Model::Slim, None));
    assert!(skin.image.unwrap().starts_with("data:image/png;base64,"));
    let capes: Vec<_> = look
        .capes
        .iter()
        .map(|c| (c.name.as_str(), c.active, c.image.is_some()))
        .collect();
    // A picture anywhere but at Mojang isn't fetched.
    assert_eq!(
        capes,
        [("Migrator", true, true), ("Elsewhere", false, false)]
    );
    let sent = serde_json::to_string(&look).unwrap();
    assert!(!sent.contains("secret"), "{sent}");

    // The same pictures aren't asked for again.
    world.skins.look(&world.auth, GOOSE).await.unwrap();
    assert_eq!(world.asked("GET", "/texture").await.len(), 2);
    assert_eq!(world.changes().await, 0);

    lock(&world.shop).skin = None;
    let bare = world.skins.look(&world.auth, GOOSE).await.unwrap();
    assert_eq!(bare.skin, None);
}

#[test]
fn a_profile_can_leave_things_out() {
    let read = |text: &str| serde_json::from_str::<Profile>(text);
    for bare in [
        r#"{"id":"a","name":"b"}"#,
        r#"{"skins":[],"capes":null}"#,
        r#"{"skins":[{"state":"INACTIVE","url":"x","variant":"SLIM"}]}"#,
    ] {
        assert!(read(bare).unwrap().skin().is_none(), "{bare}");
    }
    let odd = read(r#"{"skins":[{"state":"ACTIVE","url":"x","variant":"WIDE","new":1}]}"#);
    assert_eq!(odd.unwrap().skin().unwrap().model(), Model::Classic);
}

#[test]
fn pictures_only_come_from_mojang() {
    let of = |rest: &str| texture_name(&format!("{rest}/texture/0aF9"));
    assert_eq!(of("http://textures.minecraft.net").as_deref(), Some("0aF9"));
    assert_eq!(
        of("https://textures.minecraft.net").as_deref(),
        Some("0aF9")
    );
    for bad in [
        "http://textures.minecraft.net.example.com",
        "http://example.com",
        "http://textures.minecraft.net@example.com",
        "http://textures.minecraft.net:8080",
        "file://textures.minecraft.net",
        "//textures.minecraft.net",
    ] {
        assert_eq!(of(bad), None, "{bad}");
    }
    for bad in [
        "",
        "../../minecraft/profile",
        "0aF9?x=1/..",
        "0aF9/more",
        "0aF9%2e",
        "xyz",
    ] {
        let address = format!("http://textures.minecraft.net/texture/{bad}");
        let name = texture_name(&address);
        assert!(name.is_none() || name.as_deref() == Some("0aF9"), "{bad}");
    }
}

#[tokio::test]
async fn a_picture_that_is_sent_elsewhere_is_not_followed() {
    let world = world().await;
    lock(&world.shop).skin = Some(("a11d", "CLASSIC"));
    let away = format!("{}/texture/{OLD}", world.server.uri());
    Mock::given(path("/texture/a11d"))
        .respond_with(ResponseTemplate::new(302).insert_header("location", away.as_str()))
        .mount(&world.server)
        .await;
    let look = world.skins.look(&world.auth, GOOSE).await.unwrap();
    assert_eq!(look.skin.unwrap().image, None);
    assert!(world
        .asked("GET", &format!("/texture/{OLD}"))
        .await
        .is_empty());
}

#[tokio::test]
async fn putting_a_skin_on_sends_it_and_saves_the_old_one() {
    let world = world().await;
    let id = world.add("Knight.png");
    let outfit = world.skins.wear(&world.auth, GOOSE, &id).await.unwrap();

    let sent = world.asked("POST", "/minecraft/profile").await.remove(0);
    assert_eq!(sent.url.path(), "/minecraft/profile/skins");
    let header = |name: &str| sent.headers.get(name).unwrap().to_str().unwrap();
    assert_eq!(header("authorization"), format!("Bearer {TOKEN}"));
    let boundary = header("content-type")
        .strip_prefix("multipart/form-data; boundary=")
        .unwrap();
    assert!((1..=70).contains(&boundary.len()));
    let (png, _, model) = world.skins.library.get(&id).unwrap();
    assert_eq!(model, Model::Slim);
    let mut wanted = format!(
        "--{boundary}\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\nslim\r\n\
         --{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\n\
         Content-Type: image/png\r\n\r\n"
    )
    .into_bytes();
    wanted.extend(&png);
    wanted.extend(format!("\r\n--{boundary}--\r\n").bytes());
    assert!(sent.body == wanted);

    assert_eq!(outfit.kept.as_deref(), Some("Goose's skin"));
    let names: Vec<_> = outfit.skins.iter().map(|s| s.name.as_str()).collect();
    assert_eq!(names, ["Goose's skin", "Knight"]);
    let worn = outfit.look.skin.unwrap();
    assert_eq!((worn.saved, worn.model), (Some(id.clone()), Model::Slim));
    assert_eq!(worn.image.as_ref(), Some(&outfit.skins[1].image));

    // Back to the old one. Both are in the library now, so nothing is saved again.
    let old = outfit.skins[0].id.clone();
    let back = world.skins.wear(&world.auth, GOOSE, &old).await.unwrap();
    assert_eq!((back.kept, back.skins.len()), (None, 2));
    assert_eq!(world.changes().await, 2);
}

#[tokio::test]
async fn a_skin_that_cannot_be_saved_first_stays_on() {
    let world = world().await;
    let id = world.add("Knight.png");
    lock(&world.shop).skin = Some(("404404", "CLASSIC"));
    let error = world.skins.wear(&world.auth, GOOSE, &id).await.unwrap_err();
    assert_eq!(error.title, "The skin you wear now couldn't be saved");
    let error = world.skins.take_off(&world.auth, GOOSE).await.unwrap_err();
    assert!(error.detail.starts_with("So it wasn't changed"));
    assert!(world.skins.wear(&world.auth, GOOSE, "../x").await.is_err());
    assert_eq!(world.changes().await, 0);
}

#[tokio::test]
async fn the_worn_skin_is_saved_when_asked_and_when_taken_off() {
    let world = world().await;
    let saved = world.skins.save_worn(&world.auth, GOOSE).await.unwrap();
    assert_eq!(saved.kept.as_deref(), Some("Goose's skin"));
    assert_eq!(
        saved.look.skin.unwrap().saved,
        Some(saved.skins[0].id.clone())
    );
    assert_eq!(saved.skins[0].model, Model::Slim);
    let again = world.skins.save_worn(&world.auth, GOOSE).await.unwrap();
    assert_eq!((again.kept, again.skins.len()), (None, 1));

    world.skins.take_off(&world.auth, GOOSE).await.unwrap();
    let sent = world.asked("DELETE", "/minecraft").await.remove(0);
    assert_eq!(sent.url.path(), "/minecraft/profile/skins/active");
}

#[tokio::test]
async fn capes_are_put_on_and_taken_off() {
    let world = world().await;
    let worn = |look: &Look| {
        let on = look.capes.iter().filter(|c| c.active);
        on.map(|c| c.id.clone()).collect::<Vec<_>>()
    };
    let put = world.skins.wear_cape(&world.auth, GOOSE, Some("c2")).await;
    assert_eq!(worn(&put.unwrap()), ["c2"]);
    let sent = world.asked("PUT", "/minecraft").await.remove(0);
    assert_eq!(sent.url.path(), "/minecraft/profile/capes/active");
    let body: Value = serde_json::from_slice(&sent.body).unwrap();
    assert_eq!(body, json!({"capeId": "c2"}));

    let none = world.skins.wear_cape(&world.auth, GOOSE, None).await;
    assert!(worn(&none.unwrap()).is_empty());
    let sent = world.asked("DELETE", "/minecraft").await.remove(0);
    assert_eq!(sent.url.path(), "/minecraft/profile/capes/active");
}

#[tokio::test]
async fn every_refusal_is_explained() {
    let world = world().await;
    let id = world.add("Knight.png");
    let technical = json!({"errorMessage": "Could not validate image data.", "path": "/x"});
    for (status, title, detail) in [
        (
            400,
            "Minecraft refused this skin",
            "You still wear the one you had",
        ),
        (
            403,
            "This account isn't allowed to do that",
            "Sign in at minecraft.net",
        ),
        (
            404,
            "This account has no Minecraft profile",
            "Sign in with the account",
        ),
        (
            500,
            "Minecraft's skin service isn't working",
            "Nothing was changed",
        ),
        (
            503,
            "Minecraft's skin service isn't working",
            "Nothing was changed",
        ),
    ] {
        let answer = ResponseTemplate::new(status).set_body_json(&technical);
        lock(&world.shop).refuses = Some(answer);
        let error = world.skins.wear(&world.auth, GOOSE, &id).await.unwrap_err();
        assert_eq!((error.code, error.title.as_str()), ("refused", title));
        assert!(error.detail.starts_with(detail), "{error}");
        assert!(!error.to_string().contains("validate"));
        assert!(!error.to_string().contains("secret"));
    }
    lock(&world.shop).refuses = Some(ResponseTemplate::new(400));
    let cape = world.skins.wear_cape(&world.auth, GOOSE, Some("c9")).await;
    assert_eq!(cape.unwrap_err().title, "Minecraft refused this cape");
    let looking = refusal(StatusCode::BAD_GATEWAY, Wish::See);
    assert_eq!(looking.detail, "Try again in a few minutes");
}

#[tokio::test]
async fn after_too_many_requests_mojang_is_left_alone() {
    let world = world().await;
    let id = world.add("Knight.png");
    let slow = ResponseTemplate::new(429).insert_header("retry-after", "150");
    lock(&world.shop).refuses = Some(slow);
    let error = world.skins.wear(&world.auth, GOOSE, &id).await.unwrap_err();
    assert_eq!(error.code, "too-many");
    assert_eq!(error.title, "Minecraft wants you to wait");
    assert!(error.detail.ends_with("Try again in 3 minutes"), "{error}");

    let before = world.server.received_requests().await.unwrap().len();
    let again = world.skins.wear(&world.auth, GOOSE, &id).await.unwrap_err();
    assert_eq!(again.code, "too-many");
    assert!(world.skins.look(&world.auth, GOOSE).await.is_err());
    let after = world.server.received_requests().await.unwrap().len();
    assert_eq!(before, after, "nothing was sent while waiting");

    *lock(&world.skins.resting) = Some(Instant::now());
    assert!(world.skins.look(&world.auth, GOOSE).await.is_ok());
    let shortest = too_many(Duration::from_secs(3)).detail;
    assert!(shortest.ends_with("in a minute"));
}

#[tokio::test]
async fn a_token_that_stopped_working_is_replaced_once() {
    let first = world().await;
    let turned_down = ResponseTemplate::new(401);
    Mock::given(path("/minecraft/profile/capes/active"))
        .respond_with(turned_down.clone())
        .up_to_n_times(1)
        .with_priority(1)
        .mount(&first.server)
        .await;
    let off = first.skins.wear_cape(&first.auth, GOOSE, None).await;
    assert!(off.is_ok());
    assert_eq!(first.asked("POST", "/token").await.len(), 2);

    let second = world().await;
    lock(&second.shop).refuses = Some(turned_down);
    let error = second.skins.wear_cape(&second.auth, GOOSE, None).await;
    let error = error.unwrap_err();
    assert_eq!(error.code, "auth-expired");
    assert_eq!(error.title, "Your sign-in has expired");
    assert_eq!(second.asked("DELETE", "/minecraft").await.len(), 2);
}

#[tokio::test]
async fn without_a_sign_in_or_internet_it_says_so() {
    let world = world().await;
    let error = world.skins.look(&world.auth, "gone").await.unwrap_err();
    assert_eq!(error.title, "That account isn't signed in any more");

    let mut away = Skins::new(&Paths::new(world.dir.path().into()), crate::http()).unwrap();
    // Nothing listens there.
    away.api = "http://127.0.0.1:1".into();
    let error = away.look(&world.auth, GOOSE).await.unwrap_err();
    assert_eq!(
        (error.code, error.title.as_str()),
        ("offline", "Couldn't connect")
    );

    let strange = MockServer::start().await;
    Mock::given(path_regex("."))
        .respond_with(ResponseTemplate::new(200).set_body_string("<html>Sign in to the wifi"))
        .mount(&strange)
        .await;
    away.api = strange.uri();
    let error = away.look(&world.auth, GOOSE).await.unwrap_err();
    assert_eq!(error.title, "Minecraft's answer made no sense");
}

#[tokio::test]
async fn an_offline_account_is_told_so_and_nothing_is_sent() {
    let world = world().await;
    let id = world.add("Knight.png");
    let auth = world.auth.offline("Duck");
    let duck = auth.accounts().remove(0).uuid;
    let refused = [
        world.skins.look(&auth, &duck).await.unwrap_err(),
        world.skins.wear(&auth, &duck, &id).await.unwrap_err(),
        world.skins.save_worn(&auth, &duck).await.unwrap_err(),
        world.skins.take_off(&auth, &duck).await.unwrap_err(),
        world.skins.wear_cape(&auth, &duck, None).await.unwrap_err(),
    ];
    assert!(refused.iter().all(|e| e.code == "auth-offline"));
    assert!(world.server.received_requests().await.unwrap().is_empty());
    assert_eq!(world.skins.library.list().len(), 1);
}

#[tokio::test]
async fn a_look_during_a_change_is_from_after_it() {
    let world = world().await;
    let id = world.add("Knight.png");
    let looking = async {
        tokio::task::yield_now().await;
        world.skins.look(&world.auth, GOOSE).await.unwrap()
    };
    let (worn, look) = tokio::join!(world.skins.wear(&world.auth, GOOSE, &id), looking);
    worn.unwrap();
    assert_eq!(look.skin.unwrap().saved, Some(id));
}

#[tokio::test]
async fn a_worn_skin_with_a_damaged_copy_is_saved_again_first() {
    let world = world().await;
    let id = world.add("Knight.png");
    let saved = world.skins.save_worn(&world.auth, GOOSE).await.unwrap();
    let old = saved.look.skin.unwrap().saved.unwrap();
    let copy = world.dir.path().join(format!("data/skins/{old}.png"));
    std::fs::write(&copy, "").unwrap();
    let look = world.skins.look(&world.auth, GOOSE).await.unwrap();
    assert_eq!(look.skin.unwrap().saved, None);

    let outfit = world.skins.wear(&world.auth, GOOSE, &id).await.unwrap();
    assert_eq!(outfit.kept.as_deref(), Some("Goose's skin"));
    assert!(outfit.skins.iter().any(|s| s.id == old));
}
