//! News is the release notes on GitHub. Quiet when there are none.

use std::path::Path;
use std::time::{Duration, SystemTime};

use serde::{Deserialize, Serialize};

use crate::error::Result;
use crate::fsx;
use crate::settings::ReleaseChannel;

pub const RELEASES: &str = "https://api.github.com/repos/G0Osey99/Gooseify/releases?per_page=10";
const FRESH: Duration = Duration::from_secs(30 * 60);

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct NewsItem {
    pub version: String,
    pub title: String,
    pub body: String,
    pub date: String,
    pub url: String,
    #[serde(default)]
    pub beta: bool,
}

#[derive(Deserialize)]
struct Release {
    tag_name: String,
    name: Option<String>,
    body: Option<String>,
    published_at: Option<String>,
    html_url: String,
    draft: bool,
    prerelease: bool,
    assets: Vec<Asset>,
}

#[derive(Deserialize)]
struct Asset {
    name: String,
}

/// Nothing for one that isn't out: players can't get it before it has the file `channel` looks for.
fn item(release: Release) -> Option<NewsItem> {
    if release.draft || !release.assets.iter().any(|a| a.name == "client.json") {
        return None;
    }
    let version = release.tag_name.trim_start_matches('v').to_owned();
    let title = release.name.filter(|n| !n.is_empty());
    Some(NewsItem {
        title: title.unwrap_or_else(|| format!("Gooseify {version}")),
        body: release.body.unwrap_or_default(),
        date: release.published_at?,
        url: release.html_url,
        beta: release.prerelease,
        version,
    })
}

async fn fetch(http: &reqwest::Client, url: &str) -> Result<Vec<NewsItem>> {
    let releases: Vec<Release> = http
        .get(url)
        .send()
        .await?
        .error_for_status()?
        .json()
        .await?;
    Ok(releases.into_iter().filter_map(item).collect())
}

fn age(path: &Path) -> Option<Duration> {
    let modified = std::fs::metadata(path).ok()?.modified().ok()?;
    SystemTime::now().duration_since(modified).ok()
}

/// Betas are news only on the beta channel.
pub async fn news(
    http: &reqwest::Client,
    url: &str,
    cache: &Path,
    channel: ReleaseChannel,
) -> Vec<NewsItem> {
    let mut items = releases(http, url, cache).await;
    items.retain(|item| channel == ReleaseChannel::Beta || !item.beta);
    items
}

async fn releases(http: &reqwest::Client, url: &str, cache: &Path) -> Vec<NewsItem> {
    let saved: Vec<NewsItem> = fsx::read_json_or_default(cache);
    if age(cache).is_some_and(|a| a < FRESH) {
        return saved;
    }
    match fetch(http, url).await {
        Ok(items) => {
            if let Err(error) = fsx::write_json(cache, &items) {
                eprintln!("news: {error}");
            }
            items
        }
        Err(_) => saved,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;
    use wiremock::{Mock, MockServer, ResponseTemplate};

    #[tokio::test]
    async fn releases_become_news_and_are_cached() {
        let server = MockServer::start().await;
        let release = |tag: &str, draft: bool, prerelease: bool| {
            let list = if tag == "v1.4.0" {
                "built-client.json"
            } else {
                "client.json"
            };
            json!({"tag_name": tag, "name": "", "body": "notes", "published_at": "2026-01-01",
                   "html_url": "https://x", "draft": draft, "prerelease": prerelease,
                   "assets": [{"name": list}]})
        };
        Mock::given(wiremock::matchers::any())
            .respond_with(ResponseTemplate::new(200).set_body_json(json!([
                release("v1.4.0", false, true), // still being tested
                release("v1.3.0-beta.1", false, true),
                release("v1.2.0", false, false),
                release("v2", true, false)
            ])))
            .expect(1)
            .mount(&server)
            .await;
        let dir = tempfile::tempdir().unwrap();
        let cache = dir.path().join("news.json");
        let http = reqwest::Client::new();
        let first = news(&http, &server.uri(), &cache, ReleaseChannel::Stable).await;
        assert_eq!(first.len(), 1);
        assert_eq!(
            (first[0].version.as_str(), first[0].title.as_str()),
            ("1.2.0", "Gooseify 1.2.0")
        );
        let beta = news(&http, &server.uri(), &cache, ReleaseChannel::Beta).await;
        assert_eq!(beta.len(), 2);
        assert_eq!(
            (beta[0].version.as_str(), &beta[1]),
            ("1.3.0-beta.1", &first[0])
        );
        assert!(news(
            &http,
            "http://127.0.0.1:1",
            &dir.path().join("none.json"),
            ReleaseChannel::Beta
        )
        .await
        .is_empty());
    }
}
