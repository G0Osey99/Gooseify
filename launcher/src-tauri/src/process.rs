//! The one game process: started, read, and stopped.

use std::ffi::OsString;
use std::path::Path;
use std::process::{ExitStatus, Stdio};
use std::time::Duration;

use tokio::io::{AsyncBufReadExt, AsyncRead, AsyncWriteExt, BufReader};
use tokio::process::{Child, Command};
use tokio::sync::{mpsc, watch};

use crate::error::{AppError, Result};

const BATCH: Duration = Duration::from_millis(100);
/// How long the game gets to close by itself before it's forced.
const GRACE: Duration = Duration::from_secs(5);

pub fn spawn(java: &Path, args: &[OsString], folder: &Path) -> Result<Child> {
    let mut command = Command::new(java);
    command
        .args(args)
        .current_dir(folder)
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped());
    // Set for other programs; they can stop this one from starting.
    for name in ["JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS"] {
        command.env_remove(name);
    }
    command.spawn().map_err(|e| {
        AppError::new(
            "java",
            "Java couldn't be started",
            format!("{e}. Use Repair in settings"),
        )
    })
}

/// The only thing the game ever reads there. Closed afterwards, so nothing in it can wait for more.
pub async fn tell(child: &mut Child, line: &str) {
    if let Some(mut input) = child.stdin.take() {
        // A game that ended at once is reported by `watch`.
        let _ = input.write_all(line.as_bytes()).await;
    }
}

fn forward(from: impl AsyncRead + Unpin + Send + 'static, to: mpsc::Sender<String>) {
    tokio::spawn(async move {
        let mut reader = BufReader::new(from);
        let mut line = Vec::new();
        // Read as bytes: the game can print text that isn't valid UTF-8.
        while matches!(reader.read_until(b'\n', &mut line).await, Ok(n) if n > 0) {
            let text = String::from_utf8_lossy(&line).trim_end().to_owned();
            line.clear();
            if to.send(text).await.is_err() {
                return;
            }
        }
    });
}

/// Asks the process to close, so the game can save.
fn terminate(child: &mut Child) {
    #[cfg(unix)]
    if let Some(pid) = child.id().and_then(|p| i32::try_from(p).ok()) {
        // SAFETY: the child hasn't been waited for, so the id still belongs to it.
        unsafe { libc::kill(pid, libc::SIGTERM) };
        return;
    }
    #[cfg(windows)]
    if child.id().is_some_and(close_windows) {
        return;
    }
    let _ = child.start_kill();
}

/// Presses the X of every window the process has. False when it has none yet.
#[cfg(windows)]
fn close_windows(pid: u32) -> bool {
    use windows_sys::core::BOOL;
    use windows_sys::Win32::Foundation::{HWND, LPARAM};
    use windows_sys::Win32::UI::WindowsAndMessaging::{
        EnumWindows, GetWindowThreadProcessId, IsWindowVisible, PostMessageW, WM_CLOSE,
    };

    struct Search {
        pid: u32,
        asked: bool,
    }

    unsafe extern "system" fn ask(window: HWND, search: LPARAM) -> BOOL {
        // SAFETY: `search` is the `Search` below, which outlives the enumeration.
        let search = unsafe { &mut *(search as *mut Search) };
        let mut owner = 0;
        // SAFETY: `window` comes from the system, and `owner` is a valid place to write.
        unsafe {
            GetWindowThreadProcessId(window, &mut owner);
            if owner == search.pid && IsWindowVisible(window) != 0 {
                search.asked |= PostMessageW(window, WM_CLOSE, 0, 0) != 0;
            }
        }
        1
    }

    let mut search = Search { pid, asked: false };
    // SAFETY: the callback only runs during this call.
    unsafe { EnumWindows(Some(ask), &mut search as *mut Search as LPARAM) };
    search.asked
}

pub struct Exit {
    pub status: ExitStatus,
    /// The player asked for it.
    pub stopped: bool,
}

/// Passes output on in batches until the process ends.
pub async fn watch(
    mut child: Child,
    mut stop: watch::Receiver<bool>,
    mut batch: impl FnMut(Vec<String>),
) -> Result<Exit> {
    let (sender, mut lines) = mpsc::channel(1024);
    if let Some(out) = child.stdout.take() {
        forward(out, sender.clone());
    }
    if let Some(err) = child.stderr.take() {
        forward(err, sender.clone());
    }
    drop(sender);
    let mut tick = tokio::time::interval(BATCH);
    let mut pending = Vec::new();
    let mut deadline = None;
    let status = loop {
        tokio::select! {
            status = child.wait() => break status?,
            Some(line) = lines.recv() => pending.push(line),
            _ = tick.tick() => {
                if !pending.is_empty() {
                    batch(std::mem::take(&mut pending));
                }
                if deadline.is_some_and(|d| tokio::time::Instant::now() >= d) {
                    child.start_kill()?;
                }
            }
            Ok(()) = stop.changed(), if deadline.is_none() => {
                terminate(&mut child);
                deadline = Some(tokio::time::Instant::now() + GRACE);
            }
        }
    };
    // A helper the game started could hold the pipe open, so this wait is bounded.
    let _ = tokio::time::timeout(Duration::from_secs(1), async {
        while let Some(line) = lines.recv().await {
            pending.push(line);
        }
    })
    .await;
    if !pending.is_empty() {
        batch(pending);
    }
    Ok(Exit {
        status,
        stopped: deadline.is_some(),
    })
}

#[cfg(all(test, unix))]
mod tests {
    use super::*;

    fn shell(script: &str) -> Child {
        spawn(
            Path::new("/bin/sh"),
            &["-c".into(), script.into()],
            Path::new("/"),
        )
        .unwrap()
    }

    #[tokio::test]
    async fn output_and_exit_code_are_seen() {
        let (_keep, stop) = watch::channel(false);
        let mut seen = Vec::new();
        let exit = watch(shell("echo out; echo err >&2; exit 3"), stop, |l| {
            seen.extend(l)
        })
        .await
        .unwrap();
        seen.sort();
        assert_eq!(seen, ["err", "out"]);
        assert_eq!((exit.status.code(), exit.stopped), (Some(3), false));
    }

    #[tokio::test]
    async fn stopping_ends_the_process() {
        let (sender, stop) = watch::channel(false);
        let watched = tokio::spawn(watch(shell("exec sleep 60"), stop, |_| {}));
        sender.send(true).unwrap();
        let exit = tokio::time::timeout(Duration::from_secs(10), watched).await;
        assert!(exit.unwrap().unwrap().unwrap().stopped);
    }
}
