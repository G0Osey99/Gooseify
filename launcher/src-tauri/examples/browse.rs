//! Looks on Modrinth and adds things the way the launcher's Browse pages do, without a window.
//!
//! GOOSEIFY_DATA=/tmp/g cargo run --example browse -- mod zoom
//! GOOSEIFY_DATA=/tmp/g cargo run --example browse -- resourcepack --add <project id> <project id>

use std::sync::Arc;

use gooseify_launcher::game::{GameState, Host};
use gooseify_launcher::gamelog::LogLine;
use gooseify_launcher::modrinth::{self, Kind, Modrinth, Search};
use gooseify_launcher::paths::Paths;

struct Quiet;

impl Host for Quiet {
    fn state(&self, _: &GameState) {}
    fn log(&self, _: &[LogLine]) {}
}

#[tokio::main]
async fn main() -> Result<(), Box<dyn std::error::Error>> {
    if std::env::var_os("GOOSEIFY_DATA").is_none() {
        return Err("set GOOSEIFY_DATA so the real folder isn't touched".into());
    }
    let args: Vec<String> = std::env::args().skip(1).collect();
    let (kind, rest) = args.split_first().ok_or("say mod or resourcepack")?;
    let kind = match kind.as_str() {
        "mod" => Kind::Mod,
        "resourcepack" => Kind::Resourcepack,
        _ => return Err("say mod or resourcepack".into()),
    };
    let game = gooseify_launcher::build_game(Paths::from_env()?, Arc::new(Quiet))?;
    if let [flag, ids @ ..] = rest {
        if flag == "--add" {
            for id in ids {
                match modrinth::add(&game, kind, id, &|_, _| {}).await {
                    Ok(added) => println!("{id}: {added:?}"),
                    Err(e) => println!("{id}: refused. {}. {}", e.title, e.detail),
                }
            }
            return Ok(());
        }
    }
    let modrinth = Modrinth {
        http: &game.http,
        api: modrinth::API,
        paths: &game.paths,
        manifest: &game.manifest()?,
    };
    let search = Search {
        kind,
        query: rest.join(" "),
        category: None,
        offset: 0,
    };
    let found = modrinth.search(&search).await?;
    println!("{} found", found.total);
    for p in found.items {
        println!("{} {:?} {} by {}", p.id, p.standing, p.name, p.author);
    }
    Ok(())
}
