//! Accounts and sign-in: authorization code with PKCE, in the player's own browser.

mod chain;
mod loopback;
pub(crate) mod store;

use std::collections::HashMap;
use std::sync::{Arc, Mutex, MutexGuard, PoisonError};
use std::time::{Duration, Instant};

use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use base64::Engine;
use rand::RngCore;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use tokio::sync::oneshot;

pub(crate) use chain::expired;
pub use chain::Endpoints;
use chain::{Chain, MsTokens, Profile};
pub use store::{Keychain, TokenStore};

use crate::args::Session;
use crate::error::{blocking, AppError, Result};
use crate::fsx;
use crate::paths::Paths;

/// The launcher's own Microsoft application id, set when building. Never another product's.
const BUILT_IN_CLIENT_ID: &str = match option_env!("GOOSEIFY_MSA_CLIENT_ID") {
    Some(id) => id,
    None => "",
};
const SCOPE: &str = "XboxLive.signin offline_access";
const LOGIN_TIMEOUT: Duration = Duration::from_secs(300);

pub fn client_id() -> String {
    #[cfg(debug_assertions)]
    if let Ok(id) = std::env::var("GOOSEIFY_MSA_CLIENT_ID") {
        return id;
    }
    BUILT_IN_CLIENT_ID.to_owned()
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct Account {
    pub uuid: String,
    pub name: String,
    pub active: bool,
    pub expired: bool,
}

/// Offline players for developing without a Microsoft app id, such as `Goose,Duck`. The first is signed in, and every
/// sign-in brings the next. They're never saved, so they can't replace real accounts. Not in release builds.
struct Pretend {
    names: Vec<String>,
    accounts: Mutex<Vec<Account>>,
}

impl Pretend {
    #[cfg(debug_assertions)]
    fn from_env() -> Option<Self> {
        let valid = |name: &&str| {
            (3..=16).contains(&name.len())
                && name.chars().all(|c| c.is_ascii_alphanumeric() || c == '_')
        };
        let names = std::env::var("GOOSEIFY_DEV_OFFLINE").ok()?;
        let names: Vec<String> = names.split(',').filter(valid).map(str::to_owned).collect();
        let first = Self::account(names.first()?);
        Some(Self {
            names,
            accounts: Mutex::new(vec![first]),
        })
    }

    #[cfg(not(debug_assertions))]
    fn from_env() -> Option<Self> {
        None
    }

    fn account(name: &str) -> Account {
        Account {
            uuid: crate::hash::to_hex(&Sha256::digest(format!("offline:{name}"))[..16]),
            name: name.to_owned(),
            active: true,
            expired: false,
        }
    }

    async fn next(&self) -> Option<Account> {
        // About as long as it takes to look at what's on the screen meanwhile.
        tokio::time::sleep(Duration::from_secs(2)).await;
        let accounts = lock(&self.accounts);
        let new = |name: &&String| !accounts.iter().any(|a| a.name == **name);
        self.names.iter().find(new).map(|name| Self::account(name))
    }
}

pub(crate) fn random_text() -> String {
    let mut bytes = [0u8; 32];
    rand::thread_rng().fill_bytes(&mut bytes);
    URL_SAFE_NO_PAD.encode(bytes)
}

pub fn pkce_challenge(verifier: &str) -> String {
    URL_SAFE_NO_PAD.encode(Sha256::digest(verifier))
}

fn lock<T>(mutex: &Mutex<T>) -> MutexGuard<'_, T> {
    mutex.lock().unwrap_or_else(PoisonError::into_inner)
}

fn gone() -> AppError {
    AppError::new(
        "auth-expired",
        "That account isn't signed in any more",
        "Add it again to use it",
    )
}

pub struct Auth {
    paths: Paths,
    http: reqwest::Client,
    store: Arc<dyn TokenStore>,
    endpoints: Endpoints,
    client_id: String,
    /// Minecraft tokens, kept only while the launcher runs.
    tokens: Mutex<HashMap<String, (String, Instant)>>,
    /// Held while an account's token is renewed. Play and the Skins page can both need one, and the second then has the
    /// first's. Another account doesn't wait for it.
    renewing: Mutex<HashMap<String, Arc<tokio::sync::Mutex<()>>>>,
    /// Held while the list is read and written again: the window and the open game can both ask for changes.
    changing: Mutex<()>,
    pretend: Option<Pretend>,
    pending: Mutex<Option<oneshot::Sender<()>>>,
    /// Held by the one attempt that's running, so the last one has let go of its port.
    turn: tokio::sync::Mutex<()>,
}

impl Auth {
    pub fn new(
        paths: Paths,
        http: reqwest::Client,
        store: Arc<dyn TokenStore>,
        endpoints: Endpoints,
        client_id: String,
    ) -> Self {
        Self {
            paths,
            http,
            store,
            endpoints,
            client_id,
            tokens: Mutex::default(),
            renewing: Mutex::default(),
            changing: Mutex::default(),
            pretend: Pretend::from_env(),
            pending: Mutex::default(),
            turn: tokio::sync::Mutex::default(),
        }
    }

    /// As with `GOOSEIFY_DEV_OFFLINE`, for a test.
    #[cfg(test)]
    pub(crate) fn offline(mut self, name: &str) -> Self {
        self.pretend = Some(Pretend {
            names: vec![name.to_owned()],
            accounts: Mutex::new(vec![Pretend::account(name)]),
        });
        self
    }

    pub fn accounts(&self) -> Vec<Account> {
        match &self.pretend {
            Some(pretend) => lock(&pretend.accounts).clone(),
            None => fsx::read_json_or_default(&self.paths.accounts()),
        }
    }

    fn change(&self, edit: impl FnOnce(&mut Vec<Account>)) -> Result<Vec<Account>> {
        let _one = lock(&self.changing);
        let mut accounts = self.accounts();
        edit(&mut accounts);
        match &self.pretend {
            Some(pretend) => lock(&pretend.accounts).clone_from(&accounts),
            None => fsx::write_json(&self.paths.accounts(), &accounts)?,
        }
        Ok(accounts)
    }

    pub fn select(&self, uuid: &str) -> Result<Vec<Account>> {
        self.change(|accounts| {
            if accounts.iter().any(|a| a.uuid == uuid) {
                accounts.iter_mut().for_each(|a| a.active = a.uuid == uuid);
            }
        })
    }

    pub async fn remove(&self, uuid: &str) -> Result<Vec<Account>> {
        self.forget(uuid).await?;
        let left = self.change(|accounts| {
            accounts.retain(|a| a.uuid != uuid);
            if !accounts.iter().any(|a| a.active) {
                if let Some(first) = accounts.first_mut() {
                    first.active = true;
                }
            }
        })?;
        // A renewal may have saved new ones in between, and from here on it sees that the account is gone.
        self.forget(uuid).await?;
        Ok(left)
    }

    pub fn cancel_login(&self) {
        if let Some(cancel) = lock(&self.pending).take() {
            let _ = cancel.send(());
        }
    }

    /// Opens the browser through `open` and waits for the player to finish there.
    pub async fn login(&self, open: impl Fn(&str) -> Result<()>) -> Result<Account> {
        if let Some(pretend) = &self.pretend {
            if let Some(account) = pretend.next().await {
                return self.remember(account);
            }
        }
        if self.client_id.is_empty() {
            return Err(AppError::new(
                "auth-not-configured",
                "Microsoft sign-in isn't set up in this build",
                "Use a released version of Gooseify",
            ));
        }
        let (cancel, cancelled) = oneshot::channel();
        // Replacing an earlier attempt drops its sender, which cancels it.
        *lock(&self.pending) = Some(cancel);
        let attempt = async {
            let _turn = self.turn.lock().await;
            self.sign_in(open).await
        };
        tokio::select! {
            result = attempt => result,
            _ = cancelled => Err(loopback::cancelled("Start sign-in again when you're ready")),
            () = tokio::time::sleep(LOGIN_TIMEOUT) => Err(loopback::cancelled("It took too long. Try again")),
        }
    }

    async fn sign_in(&self, open: impl Fn(&str) -> Result<()>) -> Result<Account> {
        let server = loopback::Loopback::bind().await?;
        let (state, verifier) = (random_text(), random_text());
        let redirect = format!("http://localhost:{}", server.port);
        let challenge = pkce_challenge(&verifier);
        let url = url::Url::parse_with_params(
            &self.endpoints.authorize,
            [
                ("client_id", self.client_id.as_str()),
                ("response_type", "code"),
                ("redirect_uri", &redirect),
                ("scope", SCOPE),
                ("state", &state),
                ("code_challenge", &challenge),
                ("code_challenge_method", "S256"),
                ("prompt", "select_account"),
            ],
        )
        .map_err(|e| AppError::unknown("The sign-in address is invalid", e.to_string()))?;
        open(url.as_str())?;
        let code = server.code(&state).await?;
        let tokens = self
            .chain()
            .microsoft(&[
                ("client_id", &self.client_id),
                ("grant_type", "authorization_code"),
                ("code", &code),
                ("redirect_uri", &redirect),
                ("code_verifier", &verifier),
            ])
            .await?;
        let profile = self.profile(&tokens).await?;
        self.remember(Account {
            uuid: profile.uuid,
            name: profile.name,
            active: true,
            expired: false,
        })
    }

    fn chain(&self) -> Chain<'_> {
        Chain {
            http: &self.http,
            endpoints: &self.endpoints,
        }
    }

    /// Saves the new refresh token and caches the game token.
    async fn profile(&self, tokens: &MsTokens) -> Result<Profile> {
        let profile = self.chain().minecraft(&tokens.access_token).await?;
        let (store, id, refresh) = (
            self.store.clone(),
            profile.uuid.clone(),
            tokens.refresh_token.clone(),
        );
        blocking(move || store.set(&id, &refresh)).await?;
        let lifetime = Duration::from_secs(profile.expires_in.saturating_sub(600));
        lock(&self.tokens).insert(
            profile.uuid.clone(),
            (profile.token.clone(), Instant::now() + lifetime),
        );
        Ok(profile)
    }

    /// The account that just signed in becomes the active one.
    fn remember(&self, account: Account) -> Result<Account> {
        self.change(|accounts| {
            accounts.iter_mut().for_each(|a| a.active = false);
            match accounts.iter_mut().find(|a| a.uuid == account.uuid) {
                Some(known) => *known = account.clone(),
                None => accounts.push(account.clone()),
            }
        })?;
        Ok(account)
    }

    /// The active player, refreshed silently when needed.
    pub async fn session(&self) -> Result<Session> {
        let active = self.accounts().into_iter().find(|a| a.active);
        let account = active.ok_or_else(|| {
            AppError::new(
                "auth-expired",
                "You aren't signed in",
                "Sign in with Microsoft, then press Play",
            )
        })?;
        self.session_of(account).await
    }

    /// One of the accounts, whichever is active.
    pub async fn session_for(&self, uuid: &str) -> Result<Session> {
        let known = self.accounts().into_iter().find(|a| a.uuid == uuid);
        let account = known.ok_or_else(gone)?;
        self.session_of(account).await
    }

    /// Makes another account the active one, but only if its sign-in still works.
    pub async fn switch(&self, uuid: &str) -> Result<Session> {
        let session = self.session_for(uuid).await?;
        self.select(uuid)?;
        Ok(session)
    }

    /// Mojang turned this token down before its time, so the next session gets a new one.
    pub fn drop_token(&self, session: &Session) {
        let mut tokens = lock(&self.tokens);
        if matches!(tokens.get(&session.uuid), Some((token, _)) if *token == session.token) {
            tokens.remove(&session.uuid);
        }
    }

    async fn session_of(&self, account: Account) -> Result<Session> {
        if self.pretend.is_some() {
            return Ok(Session {
                name: account.name,
                uuid: account.uuid,
                token: "0".into(),
                user_type: "legacy",
            });
        }
        let (name, token) = match self.cached(&account.uuid) {
            Some(token) => (account.name, token),
            None => {
                let turn = lock(&self.renewing)
                    .entry(account.uuid.clone())
                    .or_default()
                    .clone();
                let _turn = turn.lock().await;
                // Whoever had the turn before may have brought one.
                match self.cached(&account.uuid) {
                    Some(token) => (account.name, token),
                    None => {
                        let profile = self.refresh(&account.uuid).await?;
                        (profile.name, profile.token)
                    }
                }
            }
        };
        Ok(Session {
            name,
            uuid: account.uuid,
            token,
            user_type: "msa",
        })
    }

    fn cached(&self, uuid: &str) -> Option<String> {
        let tokens = lock(&self.tokens);
        let (token, until) = tokens.get(uuid)?;
        (*until > Instant::now()).then(|| token.clone())
    }

    /// Takes an account's tokens off this computer.
    async fn forget(&self, uuid: &str) -> Result<()> {
        let (store, id) = (self.store.clone(), uuid.to_owned());
        lock(&self.tokens).remove(uuid);
        blocking(move || store.delete(&id)).await
    }

    async fn refresh(&self, uuid: &str) -> Result<Profile> {
        let (store, id) = (self.store.clone(), uuid.to_owned());
        let saved = blocking(move || store.get(&id)).await?;
        let outcome = async {
            let refresh = saved.ok_or_else(expired)?;
            let tokens = self
                .chain()
                .microsoft(&[
                    ("client_id", &self.client_id),
                    ("grant_type", "refresh_token"),
                    ("refresh_token", &refresh),
                    ("scope", SCOPE),
                ])
                .await?;
            self.profile(&tokens).await
        }
        .await;
        match outcome {
            Ok(profile) => {
                // The name may have changed since the last sign-in.
                let accounts = self.change(|accounts| {
                    for account in accounts.iter_mut().filter(|a| a.uuid == profile.uuid) {
                        account.name.clone_from(&profile.name);
                        account.expired = false;
                    }
                })?;
                // Removed while this went on: its tokens were just saved again.
                if !accounts.iter().any(|a| a.uuid == uuid) {
                    self.forget(uuid).await?;
                    return Err(gone());
                }
                Ok(profile)
            }
            Err(error) => {
                if error.code == "auth-expired" {
                    self.change(|accounts| {
                        for account in accounts.iter_mut().filter(|a| a.uuid == uuid) {
                            account.expired = true;
                        }
                    })?;
                }
                Err(error)
            }
        }
    }
}

#[cfg(test)]
mod tests;
