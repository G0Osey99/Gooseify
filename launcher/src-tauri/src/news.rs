//! News is the release notes on GitHub. Quiet when there are none.

use std::path::Path;
use std::time::{Duration, SystemTime};

use serde::{Deserialize, Serialize};

use crate::error::Result;
use crate::fsx;
use crate::settings::ReleaseChannel;

pub const RELEASES: &str = "https://api.github.com/repos/G0Osey99/Gooseify/releases?per_page=30";
const SHOWN: usize = 10;
const LAUNCHER: &str = env!("CARGO_PKG_VERSION");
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

/// The list and the launcher that saved it. One that has just updated looks again: it has new notes of its own.
#[derive(Default, Serialize, Deserialize)]
struct Saved {
    by: String,
    items: Vec<NewsItem>,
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
    let mut items: Vec<NewsItem> = releases.into_iter().filter_map(item).collect();
    // GitHub compares the tags of one day as text, which puts beta.10 below beta.9.
    items.sort_by(|a, b| b.date.cmp(&a.date));
    Ok(items)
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
    items.truncate(SHOWN);
    items
}

async fn releases(http: &reqwest::Client, url: &str, cache: &Path) -> Vec<NewsItem> {
    let mut saved: Saved = fsx::read_json_or_default(cache);
    if saved.items.is_empty() {
        // Beta 11 and older saved only the list.
        saved.items = fsx::read_json_or_default(cache);
    }
    if saved.by == LAUNCHER && age(cache).is_some_and(|a| a < FRESH) {
        return saved.items;
    }
    match fetch(http, url).await {
        Ok(items) => {
            let by = LAUNCHER.to_owned();
            let saved = Saved { by, items };
            if let Err(error) = fsx::write_json(cache, &saved) {
                eprintln!("news: {error}");
            }
            saved.items
        }
        Err(_) => saved.items,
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

    #[tokio::test]
    async fn a_launcher_that_updated_looks_again() {
        let server = MockServer::start().await;
        Mock::given(wiremock::matchers::any())
            .respond_with(ResponseTemplate::new(200).set_body_json(json!([
                {"tag_name": "v0.2.0", "name": null, "body": null, "published_at": "2026-12-24",
                 "html_url": "https://x", "draft": false, "prerelease": false,
                 "assets": [{"name": "client.json"}]}
            ])))
            .expect(2)
            .mount(&server)
            .await;
        let dir = tempfile::tempdir().unwrap();
        let cache = dir.path().join("news.json");
        let old = json!({"version": "0.1.0", "title": "Old", "body": "", "date": "2026-12-23", "url": "https://x"});
        let http = reqwest::Client::new();
        // As beta 11 and older saved it, and as another version saves it now.
        for saved in [json!([old]), json!({"by": "0.0.1", "items": [old]})] {
            std::fs::write(&cache, saved.to_string()).unwrap();
            for _ in 0..2 {
                let items = news(&http, &server.uri(), &cache, ReleaseChannel::Stable).await;
                assert_eq!(items[0].version, "0.2.0");
            }
        }
        // Better than nothing without a connection.
        for saved in [json!([old]), json!({"by": "0.0.1", "items": [old]})] {
            std::fs::write(&cache, saved.to_string()).unwrap();
            let items = news(&http, "http://127.0.0.1:1", &cache, ReleaseChannel::Stable).await;
            assert_eq!(items[0].version, "0.1.0");
        }
    }

    #[tokio::test]
    async fn the_newest_of_a_day_comes_first() {
        let server = MockServer::start().await;
        let release = |beta: u32, hour: u32| {
            json!({"tag_name": format!("v0.1.0-beta.{beta}"), "name": null, "body": null,
                   "published_at": format!("2026-12-23T{hour:02}:46:48Z"), "html_url": "https://x",
                   "draft": false, "prerelease": true, "assets": [{"name": "client.json"}]})
        };
        // The order GitHub gives them in.
        let mut listed: Vec<_> = (2..=9).rev().map(|beta| release(beta, beta)).collect();
        listed.extend([release(12, 12), release(11, 11), release(10, 10)]);
        Mock::given(wiremock::matchers::any())
            .respond_with(ResponseTemplate::new(200).set_body_json(listed))
            .mount(&server)
            .await;
        let dir = tempfile::tempdir().unwrap();
        let items = news(
            &reqwest::Client::new(),
            &server.uri(),
            &dir.path().join("news.json"),
            ReleaseChannel::Beta,
        )
        .await;
        let versions: Vec<_> = items.iter().map(|item| item.version.as_str()).collect();
        let expected: Vec<_> = (3..=12).rev().map(|n| format!("0.1.0-beta.{n}")).collect();
        assert_eq!(versions, expected);
    }
}
