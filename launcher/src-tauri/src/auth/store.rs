//! Refresh tokens live in the system keychain, nowhere else.

use crate::error::{AppError, Result};

pub trait TokenStore: Send + Sync {
    fn get(&self, account: &str) -> Result<Option<String>>;
    fn set(&self, account: &str, token: &str) -> Result<()>;
    fn delete(&self, account: &str) -> Result<()>;
}

pub struct Keychain;

const SERVICE: &str = "dev.gooseify.launcher";
/// Windows limits one credential to 2560 bytes, so long tokens are split.
const CHUNK: usize = 2400;
const MAX_CHUNKS: usize = 8;

fn failed(error: keyring::Error) -> AppError {
    AppError::unknown(
        "The system keychain couldn't be used",
        format!("{error}. Unlock your keychain, then try again"),
    )
}

fn entry(account: &str, index: usize) -> Result<keyring::Entry> {
    keyring::Entry::new(SERVICE, &format!("{account}.{index}")).map_err(failed)
}

impl TokenStore for Keychain {
    fn get(&self, account: &str) -> Result<Option<String>> {
        let mut bytes = Vec::new();
        for index in 0..MAX_CHUNKS {
            match entry(account, index)?.get_secret() {
                Ok(chunk) => bytes.extend(chunk),
                Err(keyring::Error::NoEntry) => break,
                Err(error) => return Err(failed(error)),
            }
        }
        Ok(String::from_utf8(bytes).ok().filter(|t| !t.is_empty()))
    }

    fn set(&self, account: &str, token: &str) -> Result<()> {
        if token.len() > CHUNK * MAX_CHUNKS {
            return Err(AppError::unknown(
                "The sign-in is too large to save",
                "Sign in again",
            ));
        }
        self.delete(account)?;
        for (index, chunk) in token.as_bytes().chunks(CHUNK).enumerate() {
            entry(account, index)?.set_secret(chunk).map_err(failed)?;
        }
        Ok(())
    }

    fn delete(&self, account: &str) -> Result<()> {
        for index in 0..MAX_CHUNKS {
            match entry(account, index)?.delete_credential() {
                Ok(()) => {}
                Err(keyring::Error::NoEntry) => break,
                Err(error) => return Err(failed(error)),
            }
        }
        Ok(())
    }
}

#[cfg(test)]
#[derive(Default)]
pub struct MemoryStore(std::sync::Mutex<std::collections::HashMap<String, String>>);

#[cfg(test)]
impl TokenStore for MemoryStore {
    fn get(&self, account: &str) -> Result<Option<String>> {
        Ok(self.0.lock().unwrap().get(account).cloned())
    }
    fn set(&self, account: &str, token: &str) -> Result<()> {
        self.0.lock().unwrap().insert(account.into(), token.into());
        Ok(())
    }
    fn delete(&self, account: &str) -> Result<()> {
        self.0.lock().unwrap().remove(account);
        Ok(())
    }
}
