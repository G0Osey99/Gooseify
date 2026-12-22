//! Catches the browser coming back from Microsoft on `http://localhost:<port>`.

use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::{TcpListener, TcpStream};

use crate::error::{AppError, Result};

pub struct Loopback {
    v4: TcpListener,
    /// `localhost` may mean either address.
    v6: Option<TcpListener>,
    pub port: u16,
}

const PAGE: &str = "<!doctype html><meta charset=utf-8><title>Gooseify</title>\
<body style=\"font:16px system-ui;background:#141415;color:#ededed;display:grid;place-items:center;height:90vh\">";

pub fn cancelled(detail: &str) -> AppError {
    AppError::new("auth-cancelled", "Sign-in was cancelled", detail)
}

impl Loopback {
    pub async fn bind() -> Result<Self> {
        let v4 = TcpListener::bind(("127.0.0.1", 0)).await?;
        let port = v4.local_addr()?.port();
        let v6 = TcpListener::bind(("::1", port)).await.ok();
        Ok(Self { v4, v6, port })
    }

    async fn accept(&self) -> Result<TcpStream> {
        let v6 = async {
            match &self.v6 {
                Some(listener) => listener.accept().await,
                None => std::future::pending().await,
            }
        };
        let (stream, _) = tokio::select! {
            a = self.v4.accept() => a?,
            b = v6 => b?,
        };
        Ok(stream)
    }

    /// The code from the first request carrying `state`. Other requests are turned away.
    pub async fn code(&self, state: &str) -> Result<String> {
        loop {
            let mut stream = self.accept().await?;
            let Some(query) = read_query(&mut stream).await else {
                continue;
            };
            let value = |name: &str| {
                url::form_urlencoded::parse(query.as_bytes())
                    .find(|(k, _)| k == name)
                    .map(|(_, v)| v.into_owned())
            };
            if value("state").as_deref() != Some(state) {
                reply(
                    &mut stream,
                    "400 Bad Request",
                    "This sign-in link isn't current.",
                )
                .await;
            } else if let Some(code) = value("code") {
                reply(&mut stream, "200 OK", "Signed in. You can close this tab.").await;
                return Ok(code);
            } else {
                reply(
                    &mut stream,
                    "200 OK",
                    "Sign-in didn't finish. Go back to Gooseify.",
                )
                .await;
                return Err(cancelled("Start sign-in again when you're ready"));
            }
        }
    }
}

async fn read_query(stream: &mut TcpStream) -> Option<String> {
    let mut buffer = vec![0u8; 16 * 1024];
    let mut length = 0;
    let read = async {
        while length < buffer.len() && !buffer[..length].contains(&b'\n') {
            match stream.read(&mut buffer[length..]).await {
                Ok(0) | Err(_) => break,
                Ok(n) => length += n,
            }
        }
    };
    tokio::time::timeout(std::time::Duration::from_secs(5), read)
        .await
        .ok()?;
    let request = String::from_utf8_lossy(&buffer[..length]).into_owned();
    let target = request.strip_prefix("GET ")?.split_whitespace().next()?;
    target.strip_prefix("/?").map(str::to_owned)
}

async fn reply(stream: &mut TcpStream, status: &str, message: &str) {
    let body = format!("{PAGE}<p>{message}</p>");
    let response = format!(
        "HTTP/1.1 {status}\r\nContent-Type: text/html\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
        body.len()
    );
    // The browser may already be gone; the sign-in doesn't depend on this page.
    let _ = stream.write_all(response.as_bytes()).await;
    let _ = stream.shutdown().await;
}
