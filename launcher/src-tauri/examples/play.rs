//! Installs and starts the game without a window, waits for the title screen, then stops it.
//!
//! GOOSEIFY_DATA=/tmp/g GOOSEIFY_DEV_OFFLINE=Goose cargo run --example play
//!
//! `--keep <seconds>` sets how long it stays on the title screen; `--install` only installs.

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use gooseify_launcher::game::{GameState, Host, Phase, Warning};
use gooseify_launcher::gamelog::LogLine;
use gooseify_launcher::paths::Paths;

struct Console {
    started: Instant,
    last: Mutex<(Phase, Option<String>)>,
    title: AtomicBool,
}

impl Host for Console {
    fn state(&self, state: &GameState) {
        let now = (state.phase, state.step.clone());
        let Ok(mut last) = self.last.lock() else {
            return;
        };
        if *last != now || (state.done == state.total && state.total.is_some()) {
            println!(
                "{:7.2}s {:?} {} {}",
                self.started.elapsed().as_secs_f32(),
                state.phase,
                state.step.as_deref().unwrap_or(""),
                state.total.map_or(String::new(), |t| format!(
                    "{}/{t}",
                    state.done.unwrap_or(0)
                )),
            );
            *last = now;
        }
    }

    fn warning(&self, warning: &Warning) {
        println!("warning: {}. {}", warning.title, warning.detail);
    }

    fn log(&self, lines: &[LogLine]) {
        for line in lines {
            println!(
                "{:7.2}s | {}",
                self.started.elapsed().as_secs_f32(),
                line.text
            );
            if line.text.contains("Sound engine started") {
                self.title.store(true, Ordering::Relaxed);
            }
        }
    }
}

#[tokio::main]
async fn main() -> Result<(), Box<dyn std::error::Error>> {
    if std::env::var_os("GOOSEIFY_DATA").is_none() {
        return Err("set GOOSEIFY_DATA so the real folder isn't touched".into());
    }
    let args: Vec<String> = std::env::args().skip(1).collect();
    let keep = args
        .iter()
        .position(|a| a == "--keep")
        .and_then(|i| args.get(i + 1)?.parse().ok())
        .unwrap_or(10);
    let console = Arc::new(Console {
        started: Instant::now(),
        last: Mutex::new((Phase::Idle, None)),
        title: AtomicBool::new(false),
    });
    let game = gooseify_launcher::build_game(Paths::from_env()?, console.clone())?;
    if args.iter().any(|a| a == "--install") {
        game.repair().await?;
        println!("done in {:.2}s", console.started.elapsed().as_secs_f32());
        return Ok(());
    }
    game.play(None).await?;
    println!(
        "spawned after {:.2}s",
        console.started.elapsed().as_secs_f32()
    );
    let mut on_title = None;
    while game.busy() {
        tokio::time::sleep(Duration::from_millis(200)).await;
        if console.title.load(Ordering::Relaxed) && on_title.is_none() {
            println!(
                "title screen after {:.2}s",
                console.started.elapsed().as_secs_f32()
            );
            on_title = Some(Instant::now());
        }
        let done = on_title.is_some_and(|t| t.elapsed() >= Duration::from_secs(keep));
        if done || console.started.elapsed() > Duration::from_secs(300) {
            game.stop();
        }
    }
    let state = game.state();
    println!("final: {:?} {:?}", state.phase, state.error);
    println!("title screen reached: {}", on_title.is_some());
    Ok(())
}
