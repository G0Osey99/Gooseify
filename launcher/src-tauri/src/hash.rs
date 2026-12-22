//! Checksums, and a record of which files were already checked.

use std::collections::HashMap;
use std::io::Read;
use std::path::{Path, PathBuf};
use std::sync::{Mutex, MutexGuard, PoisonError};
use std::time::UNIX_EPOCH;

use serde::{Deserialize, Serialize};
use sha1::digest::DynDigest;

use crate::error::Result;
use crate::fsx;

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Checksum {
    Sha1(String),
    Sha256(String),
    Sha512(String),
}

impl Checksum {
    pub fn hex(&self) -> &str {
        match self {
            Self::Sha1(h) | Self::Sha256(h) | Self::Sha512(h) => h,
        }
    }

    pub fn hasher(&self) -> Box<dyn DynDigest + Send> {
        match self {
            Self::Sha1(_) => Box::new(sha1::Sha1::default()),
            Self::Sha256(_) => Box::new(sha2::Sha256::default()),
            Self::Sha512(_) => Box::new(sha2::Sha512::default()),
        }
    }

    pub fn matches(&self, digest: &[u8]) -> bool {
        to_hex(digest).eq_ignore_ascii_case(self.hex())
    }
}

pub fn to_hex(bytes: &[u8]) -> String {
    bytes.iter().map(|b| format!("{b:02x}")).collect()
}

fn hash_file(path: &Path, expected: &Checksum) -> Result<bool> {
    let mut file = std::fs::File::open(path)?;
    let mut hasher = expected.hasher();
    let mut buffer = vec![0u8; 64 * 1024];
    loop {
        let read = file.read(&mut buffer)?;
        if read == 0 {
            return Ok(expected.matches(&hasher.finalize()));
        }
        hasher.update(&buffer[..read]);
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
struct Seen {
    size: u64,
    mtime: u64,
    hash: String,
}

/// Size, time and hash of files that passed, so an unchanged file isn't read again.
pub struct VerifiedCache {
    file: PathBuf,
    entries: Mutex<HashMap<String, Seen>>,
}

fn stamp(path: &Path) -> Option<(u64, u64)> {
    let meta = std::fs::metadata(path).ok().filter(|m| m.is_file())?;
    let modified = meta.modified().ok()?.duration_since(UNIX_EPOCH).ok()?;
    Some((meta.len(), u64::try_from(modified.as_nanos()).ok()?))
}

impl VerifiedCache {
    pub fn load(file: PathBuf) -> Self {
        let entries = Mutex::new(fsx::read_json_or_default(&file));
        Self { file, entries }
    }

    fn entries(&self) -> MutexGuard<'_, HashMap<String, Seen>> {
        self.entries.lock().unwrap_or_else(PoisonError::into_inner)
    }

    /// Records a file that was hashed while it was written.
    pub fn record(&self, path: &Path, expected: &Checksum) {
        if let Some((size, mtime)) = stamp(path) {
            let seen = Seen {
                size,
                mtime,
                hash: expected.hex().to_owned(),
            };
            self.entries()
                .insert(path.to_string_lossy().into_owned(), seen);
        }
    }

    /// Whether `path` holds the expected content.
    pub fn check(&self, path: &Path, expected: &Checksum) -> bool {
        let Some((size, mtime)) = stamp(path) else {
            return false;
        };
        let key = path.to_string_lossy().into_owned();
        let known = self
            .entries()
            .get(&key)
            .is_some_and(|s| s.size == size && s.mtime == mtime && s.hash == expected.hex());
        if known {
            return true;
        }
        let good = hash_file(path, expected).unwrap_or(false);
        if good {
            self.record(path, expected);
        }
        good
    }

    pub fn clear(&self) {
        self.entries().clear();
    }

    pub fn save(&self) -> Result<()> {
        let snapshot = self.entries().clone();
        fsx::write_json(&self.file, &snapshot)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const HELLO: &str = "aaf4c61ddcc5e8a2dabede0f3b482cd9aea9434d";

    #[test]
    fn an_unchanged_file_is_not_read_again_and_a_changed_one_is() {
        let dir = tempfile::tempdir().unwrap();
        let file = dir.path().join("a");
        std::fs::write(&file, "hello").unwrap();
        let cache = VerifiedCache::load(dir.path().join("cache.json"));
        let sum = Checksum::Sha1(HELLO.into());
        assert!(cache.check(&file, &sum));
        cache.save().unwrap();

        // Same size and time with other content: trusted from the record.
        let time = std::fs::metadata(&file).unwrap().modified().unwrap();
        std::fs::write(&file, "HELLO").unwrap();
        let handle = std::fs::File::options().write(true).open(&file).unwrap();
        handle.set_modified(time).unwrap();
        let again = VerifiedCache::load(dir.path().join("cache.json"));
        assert!(again.check(&file, &sum));
        again.clear();
        assert!(!again.check(&file, &sum));

        std::fs::write(&file, "longer").unwrap();
        assert!(!cache.check(&file, &sum));
        assert!(!cache.check(&dir.path().join("missing"), &sum));
    }
}
