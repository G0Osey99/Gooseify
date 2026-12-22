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

pub use chain::Endpoints;
use chain::{expired, Chain, MsTokens, Profile};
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

/// An offline player for developing without a Microsoft app id. Not in release builds.
#[cfg(debug_assertions)]
pub fn dev_session() -> Option<Session> {
    let name = std::env::var("GOOSEIFY_DEV_OFFLINE").ok()?;
    let valid = (3..=16).contains(&name.len())
        && name.chars().all(|c| c.is_ascii_alphanumeric() || c == '_');
    valid.then(|| Session {
        uuid: crate::hash::to_hex(&Sha256::digest(format!("offline:{name}"))[..16]),
        name,
        token: "0".into(),
        user_type: "legacy",
    })
}

#[cfg(not(debug_assertions))]
pub fn dev_session() -> Option<Session> {
    None
}

fn random_text() -> String {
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

pub struct Auth {
    paths: Paths,
    http: reqwest::Client,
    store: Arc<dyn TokenStore>,
    endpoints: Endpoints,
    client_id: String,
    /// Minecraft tokens, kept only while the launcher runs.
    tokens: Mutex<HashMap<String, (String, Instant)>>,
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
            pending: Mutex::default(),
            turn: tokio::sync::Mutex::default(),
        }
    }

    fn saved(&self) -> Vec<Account> {
        fsx::read_json_or_default(&self.paths.accounts())
    }

    fn write(&self, accounts: &[Account]) -> Result<()> {
        fsx::write_json(&self.paths.accounts(), &accounts)
    }

    pub fn accounts(&self) -> Vec<Account> {
        let mut accounts = self.saved();
        if accounts.is_empty() {
            accounts.extend(dev_session().map(|s| Account {
                uuid: s.uuid,
                name: s.name,
                active: true,
                expired: false,
            }));
        }
        accounts
    }

    pub fn select(&self, uuid: &str) -> Result<Vec<Account>> {
        let mut accounts = self.saved();
        if accounts.iter().any(|a| a.uuid == uuid) {
            accounts.iter_mut().for_each(|a| a.active = a.uuid == uuid);
            self.write(&accounts)?;
        }
        Ok(self.accounts())
    }

    pub async fn remove(&self, uuid: &str) -> Result<Vec<Account>> {
        let (store, id) = (self.store.clone(), uuid.to_owned());
        blocking(move || store.delete(&id)).await?;
        lock(&self.tokens).remove(uuid);
        let mut accounts = self.saved();
        accounts.retain(|a| a.uuid != uuid);
        if !accounts.iter().any(|a| a.active) {
            if let Some(first) = accounts.first_mut() {
                first.active = true;
            }
        }
        self.write(&accounts)?;
        Ok(self.accounts())
    }

    pub fn cancel_login(&self) {
        if let Some(cancel) = lock(&self.pending).take() {
            let _ = cancel.send(());
        }
    }

    /// Opens the browser through `open` and waits for the player to finish there.
    pub async fn login(&self, open: impl Fn(&str) -> Result<()>) -> Result<Account> {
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
        self.remember(&profile)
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

    fn remember(&self, profile: &Profile) -> Result<Account> {
        let account = Account {
            uuid: profile.uuid.clone(),
            name: profile.name.clone(),
            active: true,
            expired: false,
        };
        let mut accounts = self.saved();
        accounts.iter_mut().for_each(|a| a.active = false);
        match accounts.iter_mut().find(|a| a.uuid == account.uuid) {
            Some(known) => *known = account.clone(),
            None => accounts.push(account.clone()),
        }
        self.write(&accounts)?;
        Ok(account)
    }

    fn mark_expired(&self, uuid: &str) -> Result<()> {
        let mut accounts = self.saved();
        for account in accounts.iter_mut().filter(|a| a.uuid == uuid) {
            account.expired = true;
        }
        self.write(&accounts)
    }

    /// The active player, refreshed silently when needed.
    pub async fn session(&self) -> Result<Session> {
        if let Some(session) = dev_session() {
            return Ok(session);
        }
        let account = self.saved().into_iter().find(|a| a.active).ok_or_else(|| {
            AppError::new(
                "auth-expired",
                "You aren't signed in",
                "Sign in with Microsoft, then press Play",
            )
        })?;
        let cached = lock(&self.tokens)
            .get(&account.uuid)
            .filter(|(_, until)| *until > Instant::now())
            .map(|(token, _)| token.clone());
        let (name, token) = match cached {
            Some(token) => (account.name, token),
            None => {
                let profile = self.refresh(&account.uuid).await?;
                (profile.name, profile.token)
            }
        };
        Ok(Session {
            name,
            uuid: account.uuid,
            token,
            user_type: "msa",
        })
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
                let mut accounts = self.saved();
                for account in accounts.iter_mut().filter(|a| a.uuid == profile.uuid) {
                    account.name.clone_from(&profile.name);
                    account.expired = false;
                }
                self.write(&accounts)?;
                Ok(profile)
            }
            Err(error) => {
                if error.code == "auth-expired" {
                    self.mark_expired(uuid)?;
                }
                Err(error)
            }
        }
    }
}

#[cfg(test)]
mod tests;
