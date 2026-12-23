//! Bounded parallel downloads: temporary file, hash while writing, swap in, retry.

use std::path::PathBuf;
use std::sync::atomic::{AtomicU64, Ordering};
use std::time::Duration;

use futures_util::{stream, StreamExt, TryStreamExt};
use tokio::io::AsyncWriteExt;

use crate::error::{blocking, AppError, Result};
use crate::fsx::temp_path;
use crate::hash::{Checksum, VerifiedCache};

const PARALLEL: usize = 16;
const ATTEMPTS: u32 = 4;

#[derive(Debug, Clone)]
pub struct Item {
    pub url: String,
    /// Has the same file, and is tried in turn with `url`.
    pub mirror: Option<String>,
    pub path: PathBuf,
    pub checksum: Checksum,
    pub size: u64,
    /// The game runs without it, so the others go on when it can't be had.
    pub optional: bool,
}

/// The items that aren't already on disk and correct.
pub async fn missing(items: Vec<Item>, cache: std::sync::Arc<VerifiedCache>) -> Result<Vec<Item>> {
    blocking(move || {
        let mut seen = std::collections::HashSet::new();
        Ok(items
            .into_iter()
            .filter(|i| seen.insert(i.path.clone()) && !cache.check(&i.path, &i.checksum))
            .collect())
    })
    .await
}

/// Plain HTTP is only for a test server on this computer.
fn allowed(url: &str) -> bool {
    url::Url::parse(url).is_ok_and(|u| {
        u.scheme() == "https" || (u.scheme() == "http" && u.host_str() == Some("127.0.0.1"))
    })
}

pub struct Downloader<'a> {
    pub http: &'a reqwest::Client,
    pub cache: &'a VerifiedCache,
    /// First retry delay; doubled each time.
    pub backoff: Duration,
}

impl Downloader<'_> {
    /// Fetches every item, reporting the total bytes received so far. Gives the paths of the optional ones that
    /// couldn't be had.
    pub async fn fetch_all(
        &self,
        items: &[Item],
        progress: &(dyn Fn(u64) + Sync),
    ) -> Result<Vec<PathBuf>> {
        let done = AtomicU64::new(0);
        let futures: Vec<_> = items
            .iter()
            .map(|item| async {
                match self.fetch(item, &done, progress).await {
                    Err(error) if item.optional && error.is_network() => {
                        eprintln!("left out {}: {error}", item.path.display());
                        Ok(Some(item.path.clone()))
                    }
                    outcome => outcome.map(|()| None),
                }
            })
            .collect();
        let gone: Vec<Option<PathBuf>> = stream::iter(futures)
            .buffer_unordered(PARALLEL)
            .try_collect()
            .await?;
        Ok(gone.into_iter().flatten().collect())
    }

    async fn fetch(
        &self,
        item: &Item,
        done: &AtomicU64,
        progress: &(dyn Fn(u64) + Sync),
    ) -> Result<()> {
        let mut attempt = 0;
        loop {
            let mut received = 0;
            let url = match &item.mirror {
                Some(mirror) if attempt % 2 == 1 => mirror,
                _ => &item.url,
            };
            let outcome = self.attempt(item, url, done, &mut received, progress);
            let outcome = outcome.await;
            let Err(error) = outcome else { return Ok(()) };
            done.fetch_sub(received, Ordering::Relaxed);
            let _ = tokio::fs::remove_file(temp_path(&item.path)).await;
            attempt += 1;
            if attempt == ATTEMPTS || error.code == "disk" {
                return Err(error);
            }
            tokio::time::sleep(self.backoff * 2u32.pow(attempt - 1)).await;
        }
    }

    async fn attempt(
        &self,
        item: &Item,
        url: &str,
        done: &AtomicU64,
        received: &mut u64,
        progress: &(dyn Fn(u64) + Sync),
    ) -> Result<()> {
        if !allowed(url) {
            return Err(AppError::download(
                "A file has an unsafe address. Report this to us",
            ));
        }
        if let Some(parent) = item.path.parent() {
            tokio::fs::create_dir_all(parent).await?;
        }
        let response = self.http.get(url).send().await?.error_for_status()?;
        let temp = temp_path(&item.path);
        let mut file = tokio::fs::File::create(&temp).await?;
        let mut hasher = item.checksum.hasher();
        let mut body = response.bytes_stream();
        while let Some(chunk) = body.next().await {
            let chunk = chunk?;
            *received += chunk.len() as u64;
            if *received > item.size {
                return Err(wrong(item));
            }
            hasher.update(&chunk);
            file.write_all(&chunk).await?;
            let length = chunk.len() as u64;
            progress(done.fetch_add(length, Ordering::Relaxed) + length);
        }
        file.flush().await?;
        drop(file);
        if *received != item.size || !item.checksum.matches(&hasher.finalize()) {
            return Err(wrong(item));
        }
        tokio::fs::rename(&temp, &item.path).await?;
        self.cache.record(&item.path, &item.checksum);
        Ok(())
    }
}

fn wrong(item: &Item) -> AppError {
    let name = item.path.file_name().unwrap_or_default().to_string_lossy();
    AppError::download(format!(
        "{name} arrived damaged or changed. Try again in a minute"
    ))
}

#[cfg(test)]
mod tests {
    use super::*;
    use wiremock::matchers::path;
    use wiremock::{Mock, MockServer, ResponseTemplate};

    const HELLO: &str = "aaf4c61ddcc5e8a2dabede0f3b482cd9aea9434d";

    fn item(server: &MockServer, dir: &std::path::Path, hash: &str) -> Item {
        Item {
            url: format!("{}/f", server.uri()),
            mirror: None,
            path: dir.join("sub/f"),
            checksum: Checksum::Sha1(hash.into()),
            size: 5,
            optional: false,
        }
    }

    async fn run(items: &[Item], dir: &std::path::Path) -> Result<Vec<PathBuf>> {
        let cache = VerifiedCache::load(dir.join("cache.json"));
        let http = reqwest::Client::new();
        let downloader = Downloader {
            http: &http,
            cache: &cache,
            backoff: Duration::from_millis(1),
        };
        downloader.fetch_all(items, &|_| {}).await
    }

    #[tokio::test]
    async fn a_failed_request_is_retried_and_the_file_swapped_in() {
        let server = MockServer::start().await;
        Mock::given(path("/f"))
            .respond_with(ResponseTemplate::new(503))
            .up_to_n_times(2)
            .mount(&server)
            .await;
        Mock::given(path("/f"))
            .respond_with(ResponseTemplate::new(200).set_body_string("hello"))
            .mount(&server)
            .await;
        let dir = tempfile::tempdir().unwrap();
        let items = [item(&server, dir.path(), HELLO)];
        run(&items, dir.path()).await.unwrap();
        assert_eq!(std::fs::read_to_string(&items[0].path).unwrap(), "hello");
        assert!(!temp_path(&items[0].path).exists());
    }

    #[tokio::test]
    async fn a_wrong_hash_never_reaches_the_final_name() {
        let server = MockServer::start().await;
        Mock::given(path("/f"))
            .respond_with(ResponseTemplate::new(200).set_body_string("HELLO"))
            .expect(u64::from(ATTEMPTS))
            .mount(&server)
            .await;
        let dir = tempfile::tempdir().unwrap();
        let items = [item(&server, dir.path(), HELLO)];
        assert_eq!(run(&items, dir.path()).await.unwrap_err().code, "download");
        assert!(!items[0].path.exists() && !temp_path(&items[0].path).exists());
    }

    #[tokio::test]
    async fn the_second_address_is_used_when_the_first_is_down_and_checked_the_same() {
        let server = MockServer::start().await;
        for (name, body) in [("/f", "hello"), ("/other", "HELLO")] {
            Mock::given(path(name))
                .respond_with(ResponseTemplate::new(200).set_body_string(body))
                .mount(&server)
                .await;
        }
        let dir = tempfile::tempdir().unwrap();
        let mut item = item(&server, dir.path(), HELLO);
        item.url = "http://127.0.0.1:1/f".into();
        item.mirror = Some(format!("{}/other", server.uri()));
        assert!(run(&[item.clone()], dir.path()).await.is_err());
        assert!(!item.path.exists() && !temp_path(&item.path).exists());
        item.mirror = Some(format!("{}/f", server.uri()));
        run(&[item.clone()], dir.path()).await.unwrap();
        assert_eq!(std::fs::read_to_string(&item.path).unwrap(), "hello");
    }

    #[tokio::test]
    async fn only_an_optional_file_may_be_missing_and_the_others_still_arrive() {
        let server = MockServer::start().await;
        Mock::given(path("/f"))
            .respond_with(ResponseTemplate::new(200).set_body_string("hello"))
            .mount(&server)
            .await;
        let dir = tempfile::tempdir().unwrap();
        let mut gone = Item {
            url: format!("{}/gone", server.uri()),
            path: dir.path().join("gone"),
            optional: true,
            ..item(&server, dir.path(), HELLO)
        };
        let items = [gone.clone(), item(&server, dir.path(), HELLO)];
        let missing = run(&items, dir.path()).await.unwrap();
        assert_eq!(missing, [gone.path.clone()]);
        assert!(items[1].path.exists());

        gone.optional = false;
        let error = run(&[gone.clone()], dir.path()).await.unwrap_err();
        assert_eq!(error.code, "download");
        // One host that can't be reached is no reason to stop either.
        gone.url = "http://127.0.0.1:1/f".into();
        let error = run(&[gone.clone()], dir.path()).await.unwrap_err();
        assert_eq!(error.code, "offline");
        assert!(error.detail.starts_with("127.0.0.1 can't be reached"));
        gone.optional = true;
        assert_eq!(run(&[gone], dir.path()).await.unwrap().len(), 1);
    }

    #[test]
    fn only_https_leaves_the_computer() {
        assert!(allowed("https://example.com/a"));
        assert!(!allowed("http://example.com/a"));
        assert!(!allowed("file:///etc/passwd"));
    }
}
