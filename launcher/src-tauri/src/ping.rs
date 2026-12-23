//! The server list ping of protocol 47 (Minecraft 1.8), with SRV lookup.

use std::time::{Duration, Instant};

use hickory_resolver::proto::rr::RData;
use hickory_resolver::TokioResolver;
use serde::Serialize;
use serde_json::Value;
use tokio::io::{AsyncRead, AsyncReadExt, AsyncWriteExt};
use tokio::net::TcpStream;

use crate::args::server_address;
use crate::error::Result;

const TIMEOUT: Duration = Duration::from_secs(5);
const PROTOCOL: i32 = 47;
/// A reply with a large icon is still far below this.
const MAX_PACKET: usize = 1 << 20;

#[derive(Debug, Serialize, Default, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct ServerStatus {
    pub online: bool,
    pub players: u32,
    pub max: u32,
    pub ping_ms: u32,
}

fn put_varint(out: &mut Vec<u8>, value: i32) {
    let mut rest = value as u32;
    loop {
        let byte = (rest & 0x7f) as u8;
        rest >>= 7;
        out.push(if rest == 0 { byte } else { byte | 0x80 });
        if rest == 0 {
            return;
        }
    }
}

async fn get_varint(from: &mut (impl AsyncRead + Unpin)) -> std::io::Result<i32> {
    let mut value = 0u32;
    for shift in 0..5 {
        let byte = from.read_u8().await?;
        value |= u32::from(byte & 0x7f) << (7 * shift);
        if byte & 0x80 == 0 {
            return Ok(value as i32);
        }
    }
    Err(std::io::ErrorKind::InvalidData.into())
}

fn packet(body: &[u8]) -> Vec<u8> {
    let mut out = Vec::new();
    put_varint(&mut out, body.len() as i32);
    out.extend_from_slice(body);
    out
}

fn handshake(host: &str, port: u16) -> Vec<u8> {
    let mut body = vec![0x00];
    put_varint(&mut body, PROTOCOL);
    put_varint(&mut body, host.len() as i32);
    body.extend_from_slice(host.as_bytes());
    body.extend_from_slice(&port.to_be_bytes());
    body.push(1);
    let mut out = packet(&body);
    out.extend(packet(&[0x00]));
    out
}

/// Player counts from the JSON inside a status reply.
fn parse_status(body: &[u8]) -> Option<(u32, u32)> {
    let mut rest = body.strip_prefix(&[0x00])?;
    let start = rest.iter().position(|b| b & 0x80 == 0)? + 1;
    rest = &rest[start..];
    let json: Value = serde_json::from_slice(rest).ok()?;
    let count = |key: &str| {
        json["players"][key]
            .as_u64()
            .and_then(|n| u32::try_from(n).ok())
    };
    Some((count("online")?, count("max")?))
}

async fn exchange(host: &str, port: u16, target: (&str, u16)) -> std::io::Result<ServerStatus> {
    let invalid = || std::io::Error::from(std::io::ErrorKind::InvalidData);
    let mut stream = TcpStream::connect(target).await?;
    let sent = Instant::now();
    stream.write_all(&handshake(host, port)).await?;
    let length = usize::try_from(get_varint(&mut stream).await?).map_err(|_| invalid())?;
    if length > MAX_PACKET {
        return Err(invalid());
    }
    let mut body = vec![0; length];
    stream.read_exact(&mut body).await?;
    let ping_ms = u32::try_from(sent.elapsed().as_millis()).unwrap_or(u32::MAX);
    let (players, max) = parse_status(&body).ok_or_else(invalid)?;
    Ok(ServerStatus {
        online: true,
        players,
        max,
        ping_ms,
    })
}

async fn srv(host: &str) -> Option<(String, u16)> {
    let resolver = TokioResolver::builder_tokio().ok()?.build().ok()?;
    let found = resolver
        .srv_lookup(format!("_minecraft._tcp.{host}."))
        .await
        .ok()?;
    let record = found
        .answers()
        .iter()
        .filter_map(|answer| match &answer.data {
            RData::SRV(record) => Some(record),
            _ => None,
        })
        .min_by_key(|record| record.priority)?;
    Some((
        record.target.to_utf8().trim_end_matches('.').to_owned(),
        record.port,
    ))
}

/// An unreachable server is a status, not an error.
pub async fn status(address: &str) -> Result<ServerStatus> {
    let (host, port) = server_address(address)?;
    let ask = async {
        // Only a name without a port can be redirected by the server's DNS.
        let found = match port {
            None => srv(&host).await,
            Some(_) => None,
        };
        let (target, target_port) = found.unwrap_or((host.clone(), port.unwrap_or(25565)));
        exchange(&host, port.unwrap_or(25565), (&target, target_port)).await
    };
    Ok(tokio::time::timeout(TIMEOUT, ask)
        .await
        .ok()
        .and_then(|r| r.ok())
        .unwrap_or_default())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn reply(json: &str) -> Vec<u8> {
        let mut body = vec![0x00];
        put_varint(&mut body, json.len() as i32);
        body.extend_from_slice(json.as_bytes());
        body
    }

    #[test]
    fn status_replies_are_read_and_junk_is_refused() {
        let body = reply(r#"{"players":{"online":41000,"max":200000},"description":""}"#);
        assert_eq!(parse_status(&body), Some((41000, 200000)));
        assert_eq!(parse_status(&reply("{}")), None);
        assert_eq!(parse_status(&[1, 2, 3]), None);
        assert_eq!(parse_status(&[]), None);
    }

    #[tokio::test]
    async fn a_server_is_pinged_over_the_network() {
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let port = listener.local_addr().unwrap().port();
        tokio::spawn(async move {
            let (mut stream, _) = listener.accept().await.unwrap();
            let mut hello = vec![0; handshake("127.0.0.1", port).len()];
            stream.read_exact(&mut hello).await.unwrap();
            let out = packet(&reply(r#"{"players":{"online":3,"max":10}}"#));
            stream.write_all(&out).await.unwrap();
        });
        let found = status(&format!("127.0.0.1:{port}")).await.unwrap();
        assert_eq!((found.online, found.players, found.max), (true, 3, 10));
        assert_eq!(
            status("127.0.0.1:1").await.unwrap(),
            ServerStatus::default()
        );
    }
}
