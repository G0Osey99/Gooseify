//! Looking for a newer manifest than the shipped one. A fetched file is only used when signed.

use std::path::PathBuf;

use base64::prelude::{Engine, BASE64_STANDARD};
use minisign_verify::{PublicKey, Signature};
use serde::Deserialize;

use crate::error::{AppError, Result};
use crate::fsx;
use crate::manifest::{Manifest, SHIPPED};
use crate::paths::Paths;
use crate::settings::ReleaseChannel;

/// The public half of the key releases are signed with, as `tauri signer generate` writes it. Set when
/// building. Without it the shipped manifest is the only one used and nothing is fetched.
pub const UPDATE_PUBLIC_KEY: &str = match option_env!("GOOSEIFY_UPDATE_PUBLIC_KEY") {
    Some(key) => key,
    None => "",
};

#[derive(Debug, Clone)]
pub struct Source {
    pub public_key: String,
    /// `https://github.com/G0Osey99/Gooseify/releases/latest/download`
    pub latest: String,
    /// The releases list of the API.
    pub releases: String,
}

/// Where test builds look instead of GitHub, set when building. `tools/updatetest.mjs` uses it.
const TEST_SOURCE: Option<&str> = option_env!("GOOSEIFY_UPDATE_SOURCE");

impl Default for Source {
    fn default() -> Self {
        if let Some(base) = TEST_SOURCE.filter(|base| !base.is_empty()) {
            return Self {
                public_key: UPDATE_PUBLIC_KEY.into(),
                latest: base.into(),
                releases: format!("{base}/releases.json"),
            };
        }
        Self {
            public_key: UPDATE_PUBLIC_KEY.into(),
            latest: "https://github.com/G0Osey99/Gooseify/releases/latest/download".into(),
            releases: "https://api.github.com/repos/G0Osey99/Gooseify/releases?per_page=10".into(),
        }
    }
}

#[derive(Deserialize)]
struct Release {
    assets: Vec<Asset>,
}

#[derive(Deserialize)]
struct Asset {
    name: String,
    browser_download_url: String,
}

/// Tauri's tool wraps minisign's text files in base64. This gives the text of either.
fn unwrapped(text: &str) -> String {
    BASE64_STANDARD
        .decode(text.trim())
        .ok()
        .and_then(|bytes| String::from_utf8(bytes).ok())
        .unwrap_or_else(|| text.to_owned())
}

/// The manifest, if `signature` is a good signature of it by `key`.
pub fn verified(key: &str, data: &[u8], signature: &str) -> Result<Manifest> {
    let bad = || AppError::download("The update list has a bad signature. It was ignored");
    let key = unwrapped(key);
    let key = key.trim().lines().last().unwrap_or_default();
    let key = PublicKey::from_base64(key).map_err(|_| bad())?;
    let signature = Signature::decode(&unwrapped(signature)).map_err(|_| bad())?;
    key.verify(data, &signature, false).map_err(|_| bad())?;
    Manifest::parse(data)
}

async fn get(http: &reqwest::Client, url: &str) -> Result<Vec<u8>> {
    let response = http.get(url).send().await?.error_for_status()?;
    Ok(response.bytes().await?.to_vec())
}

/// Where a file of the newest release is. The beta channel gets whatever came last, stable or not.
pub async fn asset(
    http: &reqwest::Client,
    source: &Source,
    channel: ReleaseChannel,
    name: &str,
) -> Result<String> {
    if channel == ReleaseChannel::Stable {
        return Ok(format!("{}/{name}", source.latest));
    }
    let releases: Vec<Release> = serde_json::from_slice(&get(http, &source.releases).await?)?;
    releases
        .iter()
        .find_map(|r| r.assets.iter().find(|a| a.name == name))
        .map(|a| a.browser_download_url.clone())
        .ok_or_else(|| AppError::download("There is no release yet"))
}

fn newest(a: Manifest, b: Option<Manifest>) -> Manifest {
    match b {
        Some(b) if b.sequence > a.sequence => b,
        _ => a,
    }
}

/// Whether a download takes the place of what's here. An older file is still correctly signed, so saving it
/// would let whoever serves it move a player back to files that have since been replaced.
fn replaces(local: &Manifest, fetched: &Manifest) -> bool {
    fetched.sequence > local.sequence
}

/// Each channel keeps its own, so going back to stable leaves the beta behind.
fn saved(paths: &Paths, channel: ReleaseChannel) -> [PathBuf; 2] {
    let name = match channel {
        ReleaseChannel::Stable => "client-stable.json",
        ReleaseChannel::Beta => "client-beta.json",
    };
    [name.to_owned(), format!("{name}.sig")].map(|n| paths.cache().join(n))
}

/// The channel's last good download, if it's newer than the shipped one.
pub fn cached(paths: &Paths, source: &Source, channel: ReleaseChannel) -> Result<Manifest> {
    let shipped = Manifest::parse(SHIPPED.as_bytes())?;
    if source.public_key.is_empty() {
        return Ok(shipped);
    }
    let [file, sig] = saved(paths, channel);
    let data = std::fs::read(file).ok();
    let signature = std::fs::read_to_string(sig).ok();
    let saved = data
        .zip(signature)
        .and_then(|(d, s)| verified(&source.public_key, &d, &s).ok());
    Ok(newest(shipped, saved))
}

/// Fetches the channel's manifest. Any failure falls back to what's already here.
pub async fn current(
    http: &reqwest::Client,
    paths: &Paths,
    source: &Source,
    channel: ReleaseChannel,
) -> Result<Manifest> {
    let local = cached(paths, source, channel)?;
    if source.public_key.is_empty() {
        return Ok(local);
    }
    let fetched = async {
        let file = asset(http, source, channel, "client.json").await?;
        let sig = format!("{file}.sig");
        let data = get(http, &file).await?;
        let signature = String::from_utf8_lossy(&get(http, &sig).await?).into_owned();
        let manifest = verified(&source.public_key, &data, &signature)?;
        if replaces(&local, &manifest) {
            let [file, sig] = saved(paths, channel);
            fsx::atomic_write(&file, &data)?;
            fsx::atomic_write(&sig, signature.as_bytes())?;
        }
        Ok::<_, AppError>(manifest)
    };
    match fetched.await {
        Ok(manifest) => Ok(newest(local, Some(manifest))),
        Err(error) => {
            eprintln!("manifest: {error}");
            Ok(local)
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    // The published example from the minisign-verify documentation; no key of ours.
    const KEY: &str = "RWQf6LRCGA9i53mlYecO4IzT51TGPpvWucNSCh1CBM0QTaLn73Y7GFO3";
    const SIGNATURE: &str = "untrusted comment: signature from minisign secret key
RUQf6LRCGA9i559r3g7V1qNyJDApGip8MfqcadIgT9CuhV3EMhHoN1mGTkUidF/z7SrlQgXdy8ofjb7bNJJylDOocrCo8KLzZwo=
trusted comment: timestamp:1633700835\tfile:test\tprehashed
wLMDjy9FLAuxZ3q4NlEvkgtyhrr0gtTu6KC4KBJdITbbOeAi1zBIYo0v4iTgt8jJpIidRJnp94ABQkJAgAooBQ==";

    #[test]
    fn only_a_good_signature_gets_past_the_check() {
        let key = PublicKey::from_base64(KEY).unwrap();
        let signature = Signature::decode(SIGNATURE).unwrap();
        assert!(key.verify(b"test", &signature, false).is_ok());
        assert!(verified(KEY, SHIPPED.as_bytes(), SIGNATURE).is_err());
        assert!(verified(KEY, b"test", "junk").is_err());
    }

    #[test]
    fn an_older_download_never_takes_the_place_of_a_newer_one() {
        let at = |sequence| {
            let mut manifest = Manifest::parse(SHIPPED.as_bytes()).unwrap();
            manifest.sequence = sequence;
            manifest
        };
        assert!(replaces(&at(5), &at(6)));
        assert!(!replaces(&at(5), &at(5)));
        assert!(!replaces(&at(5), &at(4)));
    }

    #[test]
    fn channels_keep_their_own_download() {
        let paths = Paths::new("/tmp/x".into());
        let [stable, beta] =
            [ReleaseChannel::Stable, ReleaseChannel::Beta].map(|c| saved(&paths, c));
        assert!(stable.iter().all(|s| !beta.contains(s)));
    }

    #[test]
    fn keys_and_signatures_are_read_as_tauri_writes_them() {
        let file = format!("untrusted comment: minisign public key\n{KEY}\n");
        let wrapped = BASE64_STANDARD.encode(&file);
        assert_eq!(unwrapped(&wrapped).trim().lines().last(), Some(KEY));
        assert_eq!(unwrapped(KEY), KEY);
        let signature = BASE64_STANDARD.encode(SIGNATURE);
        assert!(Signature::decode(&unwrapped(&signature)).is_ok());
    }

    #[tokio::test]
    async fn without_a_key_the_shipped_manifest_is_used_and_nothing_is_fetched() {
        let dir = tempfile::tempdir().unwrap();
        let source = Source {
            latest: "http://127.0.0.1:1".into(),
            ..Source::default()
        };
        let paths = Paths::new(dir.path().into());
        let manifest = current(
            &reqwest::Client::new(),
            &paths,
            &source,
            ReleaseChannel::Stable,
        )
        .await
        .unwrap();
        assert_eq!(manifest.minecraft.version, "1.8.9");
    }
}
