//! Every failure reaches the interface as an [`AppError`]: what happened, then what to do.

use std::fmt;

use serde::Serialize;

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct AppError {
    pub code: &'static str,
    pub title: String,
    pub detail: String,
}

pub type Result<T> = std::result::Result<T, AppError>;

impl AppError {
    pub fn new(code: &'static str, title: impl Into<String>, detail: impl Into<String>) -> Self {
        Self {
            code,
            title: title.into(),
            detail: detail.into(),
        }
    }

    pub fn unknown(title: impl Into<String>, detail: impl Into<String>) -> Self {
        Self::new("unknown", title, detail)
    }

    pub fn download(detail: impl Into<String>) -> Self {
        Self::new("download", "A download failed", detail)
    }

    /// Names the site, as the rest of the internet may well be there.
    pub fn unreachable(host: Option<&str>) -> Self {
        let site = host.map_or(String::new(), |host| format!("{host} can't be reached. "));
        Self::new(
            "offline",
            "Couldn't connect",
            format!("{site}Check your connection and antivirus, then try again"),
        )
    }

    pub fn busy() -> Self {
        Self::new(
            "busy",
            "The launcher is busy",
            "Wait for the game or the update to finish, then try again",
        )
    }

    /// A file couldn't be fetched, which says nothing about what is already here.
    pub fn is_network(&self) -> bool {
        matches!(self.code, "download" | "offline")
    }

    pub fn cancelled() -> Self {
        Self::unknown("Cancelled", "Nothing else to do")
    }
}

impl fmt::Display for AppError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(f, "{}: {} ({})", self.code, self.title, self.detail)
    }
}

impl std::error::Error for AppError {}

impl From<std::io::Error> for AppError {
    fn from(error: std::io::Error) -> Self {
        Self::new(
            "disk",
            "A file couldn't be read or written",
            format!("{error}. Check free disk space and folder permissions, then try again"),
        )
    }
}

impl From<reqwest::Error> for AppError {
    fn from(error: reqwest::Error) -> Self {
        if error.is_connect() || error.is_timeout() {
            return Self::unreachable(error.url().and_then(url::Url::host_str));
        }
        // The address can carry query values, so it's left out.
        Self::download(format!("{}. Try again in a minute", error.without_url()))
    }
}

impl From<serde_json::Error> for AppError {
    fn from(error: serde_json::Error) -> Self {
        Self::unknown(
            "A data file is damaged",
            format!("{error}. Use Repair in settings"),
        )
    }
}

impl From<zip::result::ZipError> for AppError {
    fn from(error: zip::result::ZipError) -> Self {
        Self::unknown(
            "An archive is damaged",
            format!("{error}. Use Repair in settings"),
        )
    }
}

impl From<tokio::task::JoinError> for AppError {
    fn from(error: tokio::task::JoinError) -> Self {
        Self::unknown("A background task stopped", format!("{error}. Try again"))
    }
}

/// Runs disk-heavy work off the async runtime.
pub async fn blocking<T, F>(work: F) -> Result<T>
where
    T: Send + 'static,
    F: FnOnce() -> Result<T> + Send + 'static,
{
    tokio::task::spawn_blocking(work).await?
}
