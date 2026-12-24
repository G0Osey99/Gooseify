//! How the open game asks for another account. The launcher keeps every sign-in and hands the game one at a time.
//!
//! The game reads a port and a secret from its standard input, which no other program can see. Each connection to that
//! port is one line of JSON asking and one line answering. The other end is `LauncherLink.java` in the mod.

use std::sync::Arc;
use std::time::Duration;

use serde::Deserialize;
use serde_json::{json, Value};
use sha2::{Digest, Sha256};
use tokio::io::{AsyncBufReadExt, AsyncReadExt, AsyncWriteExt, BufReader};
use tokio::net::{TcpListener, TcpStream};
use tokio::task::JoinSet;

use crate::args::Session;
use crate::auth::random_text;
use crate::error::Result;
use crate::game::Game;

/// More at once than one game ever needs.
const MOST_CALLS: usize = 8;
const LONGEST_REQUEST: u64 = 1024;
const PATIENCE: Duration = Duration::from_secs(5);

#[derive(Deserialize)]
struct Request {
    secret: String,
    #[serde(flatten)]
    ask: Ask,
}

#[derive(Deserialize)]
#[serde(tag = "do", rename_all = "lowercase")]
enum Ask {
    List,
    Use { uuid: String },
    Add,
    Remove { uuid: String },
}

pub struct Link {
    listener: TcpListener,
    secret: Arc<str>,
}

impl Link {
    pub async fn open() -> Result<Self> {
        Ok(Self {
            listener: TcpListener::bind(("127.0.0.1", 0)).await?,
            secret: random_text().into(),
        })
    }

    /// The line the game gets, and nobody else.
    pub fn invitation(&self) -> Result<String> {
        let port = self.listener.local_addr()?.port();
        Ok(format!("gooseify {port} {}\n", self.secret))
    }

    /// Answers until it's dropped. `browse` opens the browser for a sign-in.
    pub async fn serve(self, game: Arc<Game>, browse: fn(&str) -> Result<()>) {
        let mut calls = JoinSet::new();
        loop {
            tokio::select! {
                accepted = self.listener.accept(), if calls.len() < MOST_CALLS => match accepted {
                    Ok((stream, _)) => {
                        calls.spawn(answer(stream, self.secret.clone(), game.clone(), browse));
                    }
                    Err(error) => {
                        eprintln!("link: {error}");
                        tokio::time::sleep(Duration::from_secs(1)).await;
                    }
                },
                Some(_) = calls.join_next() => {}
            }
        }
    }
}

async fn answer(
    stream: TcpStream,
    secret: Arc<str>,
    game: Arc<Game>,
    browse: fn(&str) -> Result<()>,
) {
    let (read, mut write) = stream.into_split();
    let mut read = BufReader::new(read.take(LONGEST_REQUEST));
    let mut line = String::new();
    if !matches!(
        tokio::time::timeout(PATIENCE, read.read_line(&mut line)).await,
        Ok(Ok(_))
    ) {
        return;
    }
    let Ok(request) = serde_json::from_str::<Request>(&line) else {
        return;
    };
    // Comparing digests takes as long for a near miss as for any other.
    if Sha256::digest(&request.secret) != Sha256::digest(&*secret) {
        return;
    }
    let listing = matches!(request.ask, Ask::List);
    let outcome = match request.ask {
        Ask::List => Ok(None),
        Ask::Use { uuid } => game.auth.switch(&uuid).await.map(Some),
        Ask::Remove { uuid } => game.auth.remove(&uuid).await.map(|_| None),
        // The game hangs up when the player cancels.
        Ask::Add => tokio::select! {
            session = add(&game, browse) => session.map(Some),
            _ = read.read_u8() => return,
        },
    };
    let accounts = game.auth.accounts();
    if !listing {
        game.accounts_changed(&accounts);
    }
    let mut reply = json!({ "accounts": accounts });
    match outcome {
        Ok(Some(session)) => reply["session"] = handed(&game, session),
        Ok(None) => {}
        Err(error) => reply["error"] = json!(error),
    }
    // The game may have closed meanwhile.
    let _ = write.write_all(format!("{reply}\n").as_bytes()).await;
    let _ = write.shutdown().await;
}

async fn add(game: &Game, browse: fn(&str) -> Result<()>) -> Result<Session> {
    let account = game.auth.login(browse).await?;
    game.auth.switch(&account.uuid).await
}

/// The one place a token leaves the launcher while the game runs. It's kept out of the log from here on.
fn handed(game: &Game, session: Session) -> Value {
    let value = json!({"name": session.name, "uuid": session.uuid, "token": session.token});
    game.plays_as(session);
    value
}

#[cfg(test)]
mod tests;
