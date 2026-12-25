//! What a player wears, and the skins they keep to change into. Skins and capes are Mojang's to give: this only asks its
//! official service for the account that's signed in.

mod image;
mod library;

use std::collections::HashMap;
use std::sync::{Arc, Mutex, MutexGuard, PoisonError};
use std::time::{Duration, Instant};

use futures_util::future::join_all;
use reqwest::header::{CONTENT_TYPE, RETRY_AFTER};
use reqwest::redirect::Policy;
use reqwest::{Client, ClientBuilder, Method, RequestBuilder, Response, StatusCode};
use serde::{Deserialize, Serialize};
use serde_json::json;

use crate::args::Session;
use crate::auth::{expired, random_text, Auth};
use crate::error::{AppError, Result};
use crate::paths::Paths;

pub use image::Model;
use library::data_address;
pub use library::{Library, Saved};

const API: &str = "https://api.minecraftservices.com";
const TEXTURE_HOST: &str = "textures.minecraft.net";
/// How long to leave Mojang alone after it said there were too many requests. Going on can get an account locked.
const REST: Duration = Duration::from_secs(60);
const LONGEST_REST: Duration = Duration::from_secs(600);

/// A skin or a cape in Mojang's answer.
#[derive(Debug, Clone, Deserialize)]
struct Texture {
    #[serde(default)]
    id: String,
    #[serde(default)]
    state: String,
    #[serde(default)]
    url: String,
    variant: Option<String>,
    /// A cape's name.
    alias: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
struct Profile {
    skins: Option<Vec<Texture>>,
    capes: Option<Vec<Texture>>,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct Worn {
    /// The picture as a data address. Nothing when it couldn't be fetched.
    pub image: Option<String>,
    pub model: Model,
    /// Its id in the library, when it's there.
    pub saved: Option<String>,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct Cape {
    pub id: String,
    pub name: String,
    pub image: Option<String>,
    pub active: bool,
}

/// What an account wears, and the capes it owns.
#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct Look {
    pub uuid: String,
    pub skin: Option<Worn>,
    pub capes: Vec<Cape>,
}

/// How things are after a change.
#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct Outfit {
    pub look: Look,
    pub skins: Vec<Saved>,
    /// The name under which the skin worn before was saved, when it wasn't in the library yet.
    pub kept: Option<String>,
}

fn lock<T>(mutex: &Mutex<T>) -> MutexGuard<'_, T> {
    mutex.lock().unwrap_or_else(PoisonError::into_inner)
}

/// The name a picture has at Mojang, from its address there. Any other address gives nothing. They write theirs with
/// http, but it's only ever fetched over https.
fn texture_name(address: &str) -> Option<String> {
    let url = url::Url::parse(address).ok()?;
    let theirs = matches!(url.scheme(), "http" | "https")
        && url.host_str() == Some(TEXTURE_HOST)
        && url.port().is_none();
    let name = url.path().strip_prefix("/texture/")?;
    let plain = (1..=128).contains(&name.len()) && name.bytes().all(|b| b.is_ascii_hexdigit());
    (theirs && plain).then(|| name.to_owned())
}

impl Texture {
    fn worn(&self) -> bool {
        self.state.eq_ignore_ascii_case("active")
    }

    fn model(&self) -> Model {
        match &self.variant {
            Some(variant) if variant.eq_ignore_ascii_case("slim") => Model::Slim,
            _ => Model::Classic,
        }
    }
}

impl Profile {
    fn skin(&self) -> Option<&Texture> {
        self.skins.iter().flatten().find(|s| s.worn())
    }
}

/// The two parts Mojang asks for: which model, and the picture. Gives the body and its content type.
fn upload(model: Model, png: &[u8], boundary: &str) -> (Vec<u8>, String) {
    let mut body = format!(
        "--{boundary}\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n{}\r\n\
         --{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\n\
         Content-Type: image/png\r\n\r\n",
        model.name()
    )
    .into_bytes();
    body.extend_from_slice(png);
    body.extend_from_slice(format!("\r\n--{boundary}--\r\n").as_bytes());
    (body, format!("multipart/form-data; boundary={boundary}"))
}

fn offline_account() -> AppError {
    AppError::new(
        "auth-offline",
        "This is an offline account",
        "Skins and capes belong to Microsoft accounts. You can still look through your skins and add more",
    )
}

fn too_many(wait: Duration) -> AppError {
    let minutes = wait.as_secs().div_ceil(60).max(1);
    let time = if minutes == 1 {
        "a minute".into()
    } else {
        format!("{minutes} minutes")
    };
    AppError::new(
        "too-many",
        "Minecraft wants you to wait",
        format!("Skins were changed or looked up too often. Try again in {time}"),
    )
}

fn unreadable() -> AppError {
    AppError::unknown(
        "Minecraft's answer made no sense",
        "Try again in a few minutes. If it goes on, look for a new version of Gooseify",
    )
}

/// What a request was for, which decides what its refusal means.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Wish {
    See,
    Skin,
    Cape,
}

/// Why Mojang said no, in words. Its own aren't shown: they're for programmers.
fn refusal(status: StatusCode, wish: Wish) -> AppError {
    let (title, detail) = match (status, wish) {
        (StatusCode::UNAUTHORIZED, _) => return expired(),
        (StatusCode::NOT_FOUND, _) => (
            "This account has no Minecraft profile",
            "Sign in with the account that bought Minecraft: Java Edition",
        ),
        (StatusCode::FORBIDDEN, _) => (
            "This account isn't allowed to do that",
            "Sign in at minecraft.net to see why. A child's account may need an adult to allow it",
        ),
        (StatusCode::BAD_REQUEST | StatusCode::PAYLOAD_TOO_LARGE | StatusCode::UNSUPPORTED_MEDIA_TYPE, Wish::Skin) => (
            "Minecraft refused this skin",
            "You still wear the one you had. Save the picture again in a skin editor, or try another",
        ),
        (StatusCode::BAD_REQUEST, Wish::Cape) => (
            "Minecraft refused this cape",
            "The account may not own it any more. Reopen this page",
        ),
        (_, Wish::See) => (
            "Minecraft's skin service isn't working",
            "Try again in a few minutes",
        ),
        _ => (
            "Minecraft's skin service isn't working",
            "Nothing was changed. Try again in a few minutes",
        ),
    };
    AppError::new("refused", title, detail)
}

/// The whole answer, unless it's larger than any skin.
async fn limited(mut response: Response) -> Result<Vec<u8>> {
    let mut data = Vec::new();
    while let Some(chunk) = response.chunk().await? {
        data.extend_from_slice(&chunk);
        if data.len() as u64 > image::MOST_BYTES {
            return Err(unreadable());
        }
    }
    Ok(data)
}

pub struct Skins {
    http: Client,
    api: String,
    textures: String,
    pub library: Library,
    /// Pictures from Mojang by their name there, which always means the same picture.
    seen: Mutex<HashMap<String, Arc<Vec<u8>>>>,
    /// Held during a change, so each one starts from how the last one ended.
    turn: tokio::sync::Mutex<()>,
    resting: Mutex<Option<Instant>>,
}

impl Skins {
    pub fn new(paths: &Paths, http: ClientBuilder) -> Result<Self> {
        Ok(Self {
            // Pictures come from Mojang's own host or not at all, wherever it points.
            http: http.redirect(Policy::none()).build()?,
            api: API.into(),
            textures: format!("https://{TEXTURE_HOST}"),
            library: Library::new(paths.skins()),
            seen: Mutex::default(),
            turn: tokio::sync::Mutex::default(),
            resting: Mutex::default(),
        })
    }

    /// Sends a request as the player. A token that stopped working early is replaced once.
    async fn send(
        &self,
        auth: &Auth,
        uuid: &str,
        request: impl Fn(&Session) -> RequestBuilder,
    ) -> Result<(Response, Session)> {
        let session = Self::session(auth, uuid).await?;
        let response = request(&session).send().await?;
        if response.status() != StatusCode::UNAUTHORIZED {
            return Ok((response, session));
        }
        auth.drop_token(&session);
        let session = Self::session(auth, uuid).await?;
        Ok((request(&session).send().await?, session))
    }

    async fn session(auth: &Auth, uuid: &str) -> Result<Session> {
        let session = auth.session_for(uuid).await?;
        if session.user_type == "msa" {
            Ok(session)
        } else {
            Err(offline_account())
        }
    }

    /// Asks for something about the profile, and gives how it is afterwards with the player's name.
    async fn ask(
        &self,
        auth: &Auth,
        uuid: &str,
        wish: Wish,
        request: impl Fn() -> RequestBuilder,
    ) -> Result<(Option<Profile>, String)> {
        let left = lock(&self.resting).and_then(|end| end.checked_duration_since(Instant::now()));
        if let Some(left) = left {
            return Err(too_many(left));
        }
        let as_player = |session: &Session| request().bearer_auth(&session.token);
        let (response, session) = self.send(auth, uuid, as_player).await?;
        let status = response.status();
        if status == StatusCode::TOO_MANY_REQUESTS {
            let asked = response.headers().get(RETRY_AFTER);
            let asked = asked.and_then(|v| v.to_str().ok()?.trim().parse().ok());
            let wait = asked.map_or(REST, Duration::from_secs);
            let wait = wait.clamp(REST, LONGEST_REST);
            *lock(&self.resting) = Some(Instant::now() + wait);
            return Err(too_many(wait));
        }
        if !status.is_success() {
            return Err(refusal(status, wish));
        }
        let data = limited(response).await?;
        Ok((serde_json::from_slice(&data).ok(), session.name))
    }

    fn at(&self, method: Method, path: &str) -> RequestBuilder {
        let url = format!("{}/minecraft/profile{path}", self.api);
        self.http.request(method, url)
    }

    async fn profile(&self, auth: &Auth, uuid: &str) -> Result<(Profile, String)> {
        let request = || self.at(Method::GET, "");
        let (profile, name) = self.ask(auth, uuid, Wish::See, request).await?;
        Ok((profile.ok_or_else(unreadable)?, name))
    }

    /// Changes something. Mojang answers with the new profile; if that can't be read, it's asked for.
    async fn change(
        &self,
        auth: &Auth,
        uuid: &str,
        wish: Wish,
        request: impl Fn() -> RequestBuilder,
    ) -> Result<Profile> {
        match self.ask(auth, uuid, wish, request).await? {
            (Some(profile), _) => Ok(profile),
            (None, _) => Ok(self.profile(auth, uuid).await?.0),
        }
    }

    /// A picture from Mojang, asked for once.
    async fn picture(&self, name: &str) -> Result<Arc<Vec<u8>>> {
        if let Some(data) = lock(&self.seen).get(name) {
            return Ok(data.clone());
        }
        let url = format!("{}/texture/{name}", self.textures);
        let response = self.http.get(url).send().await?;
        if response.status() != StatusCode::OK {
            return Err(AppError::download(format!(
                "Minecraft's picture didn't come: {}. Try again in a minute",
                response.status()
            )));
        }
        let data = Arc::new(limited(response).await?);
        lock(&self.seen).insert(name.to_owned(), data.clone());
        Ok(data)
    }

    async fn look_of(&self, uuid: &str, profile: &Profile) -> Look {
        let skin = async {
            let worn = profile.skin()?;
            let name = texture_name(&worn.url);
            let data = match &name {
                Some(name) => self.picture(name).await.ok(),
                None => None,
            };
            let picture = data.and_then(|data| image::skin(&data).ok());
            Some(Worn {
                model: worn.model(),
                saved: name.and_then(|name| self.library.find(&name, picture.as_ref())),
                image: picture.and_then(|p| Some(data_address(&p.to_png().ok()?))),
            })
        };
        let cape = |cape: Texture| async move {
            let data = match texture_name(&cape.url) {
                Some(name) => self.picture(&name).await.ok(),
                None => None,
            };
            let picture = data.and_then(|data| image::cape(&data).ok());
            Cape {
                active: cape.worn(),
                image: picture.and_then(|p| Some(data_address(&p.to_png().ok()?))),
                name: cape.alias.unwrap_or_else(|| "Cape".into()),
                id: cape.id,
            }
        };
        let capes = profile.capes.iter().flatten().cloned().map(cape);
        let (skin, capes) = tokio::join!(skin, join_all(capes));
        Look {
            uuid: uuid.to_owned(),
            skin,
            capes,
        }
    }

    async fn outfit(&self, uuid: &str, profile: &Profile, kept: Option<String>) -> Outfit {
        Outfit {
            look: self.look_of(uuid, profile).await,
            skins: self.library.list(),
            kept,
        }
    }

    /// Puts the skin worn now in the library, so that changing it never loses it. Gives the name it got, if it's new.
    async fn keep(&self, profile: &Profile, player: &str) -> Result<Option<String>> {
        let Some(worn) = profile.skin() else {
            return Ok(None);
        };
        let unsaved = |detail: &str| {
            AppError::unknown(
                "The skin you wear now couldn't be saved",
                format!("So it wasn't changed. {detail}"),
            )
        };
        let odd = || unsaved("Save it from minecraft.net first, then try again");
        let name = texture_name(&worn.url).ok_or_else(odd)?;
        if self.library.find(&name, None).is_some() {
            return Ok(None);
        }
        let data = self.picture(&name).await;
        let data = data.map_err(|_| unsaved("Check your connection, then try again"))?;
        let picture = image::skin(&data).map_err(|_| odd())?;
        let title = format!("{player}'s skin");
        self.library.keep(&title, picture, worn.model(), &name)
    }

    pub async fn look(&self, auth: &Auth, uuid: &str) -> Result<Look> {
        let (profile, _) = {
            // During a change, the answer could be from before it and arrive after it.
            let _turn = self.turn.lock().await;
            self.profile(auth, uuid).await?
        };
        Ok(self.look_of(uuid, &profile).await)
    }

    pub async fn save_worn(&self, auth: &Auth, uuid: &str) -> Result<Outfit> {
        let _turn = self.turn.lock().await;
        let (profile, player) = self.profile(auth, uuid).await?;
        let kept = self.keep(&profile, &player).await?;
        Ok(self.outfit(uuid, &profile, kept).await)
    }

    /// Puts on a skin from the library.
    pub async fn wear(&self, auth: &Auth, uuid: &str, id: &str) -> Result<Outfit> {
        let _turn = self.turn.lock().await;
        let (png, _, model) = self.library.get(id)?;
        let (before, player) = self.profile(auth, uuid).await?;
        let kept = self.keep(&before, &player).await?;
        let (body, kind) = upload(model, &png, &random_text());
        let request = || {
            let post = self.at(Method::POST, "/skins");
            post.header(CONTENT_TYPE, &kind).body(body.clone())
        };
        let after = self.change(auth, uuid, Wish::Skin, request).await?;
        if let Some(name) = after.skin().and_then(|s| texture_name(&s.url)) {
            // Mojang needs a moment before it serves a new picture, and this one is known.
            lock(&self.seen).insert(name.clone(), Arc::new(png));
            // Only a help for finding it again: its pixels do that too.
            let _ = self.library.worn(id, &name);
        }
        Ok(self.outfit(uuid, &after, kept).await)
    }

    /// Goes back to the skin Minecraft gives an account without one.
    pub async fn take_off(&self, auth: &Auth, uuid: &str) -> Result<Outfit> {
        let _turn = self.turn.lock().await;
        let (before, player) = self.profile(auth, uuid).await?;
        let kept = self.keep(&before, &player).await?;
        let request = || self.at(Method::DELETE, "/skins/active");
        let after = self.change(auth, uuid, Wish::Skin, request).await?;
        Ok(self.outfit(uuid, &after, kept).await)
    }

    /// Wears one of the account's capes, or none.
    pub async fn wear_cape(&self, auth: &Auth, uuid: &str, cape: Option<&str>) -> Result<Look> {
        let _turn = self.turn.lock().await;
        let request = || match cape {
            Some(id) => self
                .at(Method::PUT, "/capes/active")
                .json(&json!({ "capeId": id })),
            None => self.at(Method::DELETE, "/capes/active"),
        };
        let after = self.change(auth, uuid, Wish::Cape, request).await?;
        Ok(self.look_of(uuid, &after).await)
    }
}

#[cfg(test)]
mod tests;
