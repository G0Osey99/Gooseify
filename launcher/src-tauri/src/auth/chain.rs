//! Microsoft, then Xbox Live, XSTS and Minecraft services.

use serde::de::DeserializeOwned;
use serde::Deserialize;
use serde_json::{json, Value};

use crate::error::{AppError, Result};

#[derive(Debug, Clone)]
pub struct Endpoints {
    pub authorize: String,
    pub token: String,
    pub xbox: String,
    pub xsts: String,
    pub minecraft: String,
}

impl Default for Endpoints {
    fn default() -> Self {
        const MS: &str = "https://login.microsoftonline.com/consumers/oauth2/v2.0";
        Self {
            authorize: format!("{MS}/authorize"),
            token: format!("{MS}/token"),
            xbox: "https://user.auth.xboxlive.com/user/authenticate".into(),
            xsts: "https://xsts.auth.xboxlive.com/xsts/authorize".into(),
            minecraft: "https://api.minecraftservices.com".into(),
        }
    }
}

#[derive(Debug, Deserialize)]
pub struct MsTokens {
    pub access_token: String,
    pub refresh_token: String,
}

#[derive(Debug)]
pub struct Profile {
    pub uuid: String,
    pub name: String,
    pub token: String,
    pub expires_in: u64,
}

pub fn expired() -> AppError {
    AppError::new("auth-expired", "Your sign-in has expired", "Sign in again")
}

fn refused(step: &str, status: reqwest::StatusCode) -> AppError {
    AppError::unknown(
        format!("{step} refused the sign-in"),
        format!("It answered {status}. Wait a few minutes, then try again"),
    )
}

/// Why XSTS says no, in words.
pub fn xsts_error(code: u64) -> AppError {
    let (title, detail) = match code {
        2148916227 => (
            "This account is banned from Xbox",
            "Sign in with another account",
        ),
        2148916233 => (
            "This account has no Xbox profile",
            "Create one at xbox.com, then sign in again",
        ),
        2148916235 => (
            "Xbox Live isn't available in your country",
            "Sign-in needs a region where Xbox Live works",
        ),
        2148916236 | 2148916237 => (
            "This account needs adult verification",
            "Verify your age at xbox.com, then sign in again",
        ),
        2148916238 => (
            "This is a child account",
            "An adult has to add it to a Microsoft family, then sign in again",
        ),
        _ => (
            "Xbox refused the sign-in",
            "Sign in at xbox.com to see why, then try again",
        ),
    };
    AppError::unknown(title, detail)
}

async fn read<T: DeserializeOwned>(response: reqwest::Response, step: &str) -> Result<T> {
    let status = response.status();
    if !status.is_success() {
        return Err(refused(step, status));
    }
    response.json().await.map_err(|_| refused(step, status))
}

pub struct Chain<'a> {
    pub http: &'a reqwest::Client,
    pub endpoints: &'a Endpoints,
}

impl Chain<'_> {
    /// Trades a code or a refresh token for Microsoft tokens.
    pub async fn microsoft(&self, form: &[(&str, &str)]) -> Result<MsTokens> {
        let response = self
            .http
            .post(&self.endpoints.token)
            .form(form)
            .send()
            .await?;
        if response.status() == reqwest::StatusCode::BAD_REQUEST {
            let body: Value = response.json().await.unwrap_or_default();
            if body["error"] == "invalid_grant" {
                return Err(expired());
            }
            return Err(refused("Microsoft", reqwest::StatusCode::BAD_REQUEST));
        }
        read(response, "Microsoft").await
    }

    async fn xbox_token(&self, url: &str, body: &Value, step: &str) -> Result<(String, String)> {
        let response = self
            .http
            .post(url)
            .header("Accept", "application/json")
            .json(body)
            .send()
            .await?;
        if response.status() == reqwest::StatusCode::UNAUTHORIZED {
            let body: Value = response.json().await.unwrap_or_default();
            return Err(xsts_error(body["XErr"].as_u64().unwrap_or_default()));
        }
        let value: Value = read(response, step).await?;
        let token = value["Token"].as_str();
        let hash = value["DisplayClaims"]["xui"][0]["uhs"].as_str();
        match (token, hash) {
            (Some(token), Some(hash)) => Ok((token.to_owned(), hash.to_owned())),
            _ => Err(refused(step, reqwest::StatusCode::OK)),
        }
    }

    async fn services_token(&self, ms_access: &str) -> Result<(String, u64)> {
        let user = json!({
            "Properties": {"AuthMethod": "RPS", "SiteName": "user.auth.xboxlive.com", "RpsTicket": format!("d={ms_access}")},
            "RelyingParty": "http://auth.xboxlive.com", "TokenType": "JWT"
        });
        let (xbl, _) = self
            .xbox_token(&self.endpoints.xbox, &user, "Xbox Live")
            .await?;
        let secure = json!({
            "Properties": {"SandboxId": "RETAIL", "UserTokens": [xbl]},
            "RelyingParty": "rp://api.minecraftservices.com/", "TokenType": "JWT"
        });
        let (xsts, hash) = self
            .xbox_token(&self.endpoints.xsts, &secure, "Xbox security")
            .await?;
        let url = format!(
            "{}/authentication/login_with_xbox",
            self.endpoints.minecraft
        );
        let body = json!({"identityToken": format!("XBL3.0 x={hash};{xsts}")});
        let response = self.http.post(url).json(&body).send().await?;
        let value: Value = read(response, "Minecraft").await?;
        let token = value["access_token"]
            .as_str()
            .ok_or_else(|| refused("Minecraft", reqwest::StatusCode::OK))?;
        Ok((
            token.to_owned(),
            value["expires_in"].as_u64().unwrap_or(3600),
        ))
    }

    async fn owns_game(&self, token: &str) -> Result<bool> {
        let url = format!("{}/entitlements/mcstore", self.endpoints.minecraft);
        let response = self.http.get(url).bearer_auth(token).send().await?;
        let value: Value = read(response, "Minecraft").await?;
        Ok(value["items"].as_array().is_some_and(|i| !i.is_empty()))
    }

    /// The Minecraft profile behind a Microsoft access token.
    pub async fn minecraft(&self, ms_access: &str) -> Result<Profile> {
        let (token, expires_in) = self.services_token(ms_access).await?;
        let entitled = self.owns_game(&token).await?;
        let url = format!("{}/minecraft/profile", self.endpoints.minecraft);
        let response = self.http.get(url).bearer_auth(&token).send().await?;
        // Game Pass owners can have an empty entitlement list, so the profile decides.
        if response.status() == reqwest::StatusCode::NOT_FOUND {
            let detail = match entitled {
                true => "Pick a player name at minecraft.net, then sign in again",
                false => "Sign in with the account that bought Minecraft: Java Edition",
            };
            return Err(AppError::new(
                "auth-no-game",
                "This account can't play Java Edition yet",
                detail,
            ));
        }
        let value: Value = read(response, "Minecraft").await?;
        match (value["id"].as_str(), value["name"].as_str()) {
            (Some(uuid), Some(name)) => Ok(Profile {
                uuid: uuid.to_owned(),
                name: name.to_owned(),
                token,
                expires_in,
            }),
            _ => Err(refused("Minecraft", reqwest::StatusCode::OK)),
        }
    }
}
