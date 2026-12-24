//! The state of the game as the interface sees it, from Play to exit.

use std::io::Write;
use std::sync::{Arc, Mutex, MutexGuard, PoisonError};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

use serde::{Deserialize, Serialize};
use tokio::sync::watch;

use crate::args::{server_address, Launch, Session};
use crate::auth::{Account, Auth};
use crate::channel::{self, Source};
use crate::commands;
use crate::crash::{self, Private, Summary};
use crate::ending;
use crate::error::{AppError, Result};
use crate::fsx;
use crate::gamelog::{redact, Level, LogBuffer, LogLine};
use crate::hash::VerifiedCache;
use crate::install::{Installed, Installer, Progress};
use crate::link::Link;
use crate::manifest::Manifest;
use crate::paths::Paths;
use crate::platform::Platform;
use crate::process;
use crate::settings::{AfterLaunch, Settings};

#[derive(Debug, Clone, Copy, Default, Serialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum Phase {
    #[default]
    Idle,
    Checking,
    Downloading,
    Launching,
    Running,
    Failed,
}

#[derive(Debug, Clone, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct GameState {
    pub phase: Phase,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub step: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub done: Option<u64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub total: Option<u64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub started_at: Option<u64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub error: Option<AppError>,
    pub installed_version: Option<String>,
    pub latest_version: Option<String>,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct Warning {
    pub title: String,
    pub detail: String,
}

/// What the game reports to: the window, or a test.
pub trait Host: Send + Sync + 'static {
    fn state(&self, state: &GameState);
    fn log(&self, lines: &[LogLine]);
    /// Something the player should know, though the game goes on.
    fn warning(&self, _warning: &Warning) {}
    /// They changed from inside the game.
    fn accounts(&self, _accounts: &[Account]) {}
    fn game_opened(&self, _after: AfterLaunch) {}
    fn game_closed(&self, _after: AfterLaunch, _failed: bool) {}
}

#[derive(Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct InstalledRecord {
    mod_version: Option<String>,
}

#[derive(Default, Serialize, Deserialize)]
struct CrashRecord {
    summary: Summary,
    report: Option<String>,
    log: String,
    /// How the process ended and how long it ran. Empty in records from before beta 4.
    #[serde(default)]
    ending: String,
    #[serde(default)]
    lasted: String,
    /// What Windows noted about the crash.
    #[serde(default)]
    notes: String,
}

/// Lines the game prints once its window is up.
const OPENED: [&str; 2] = ["Sound engine started", "LWJGL Version"];
const INSTALLED_MANIFEST: &str = "installed-manifest.json";
const PROGRESS_EVERY: Duration = Duration::from_millis(100);

fn lock<T>(mutex: &Mutex<T>) -> MutexGuard<'_, T> {
    mutex.lock().unwrap_or_else(PoisonError::into_inner)
}

fn millis() -> u64 {
    let since = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default();
    u64::try_from(since.as_millis()).unwrap_or(u64::MAX)
}

pub struct Game {
    pub paths: Paths,
    pub http: reqwest::Client,
    pub auth: Auth,
    pub platform: Platform,
    host: Arc<dyn Host>,
    source: Source,
    cache: Arc<VerifiedCache>,
    state: Mutex<GameState>,
    /// Set while something is running; sending `true` ends it.
    stop: Mutex<Option<watch::Sender<bool>>>,
    log: Mutex<LogBuffer>,
    /// Everyone the last game was played as. Their tokens stay out of its log, their names out of its crash report.
    played: Mutex<Vec<Session>>,
    reported: Mutex<Instant>,
}

pub struct Hold<'a> {
    game: &'a Game,
    /// Turns true when the player asks to stop.
    pub stop: watch::Receiver<bool>,
}

impl Drop for Hold<'_> {
    fn drop(&mut self) {
        *lock(&self.game.stop) = None;
    }
}

impl Game {
    pub fn new(
        paths: Paths,
        http: reqwest::Client,
        auth: Auth,
        source: Source,
        host: Arc<dyn Host>,
    ) -> Result<Arc<Self>> {
        let record: InstalledRecord =
            fsx::read_json_or_default(&paths.root().join("installed.json"));
        let latest =
            channel::cached(&paths, &source, Settings::load(&paths).channel)?.gooseify_version();
        let state = GameState {
            installed_version: record.mod_version,
            latest_version: latest,
            ..GameState::default()
        };
        Ok(Arc::new(Self {
            cache: Arc::new(VerifiedCache::load(paths.cache().join("verified.json"))),
            platform: Platform::current()?,
            state: Mutex::new(state),
            stop: Mutex::default(),
            log: Mutex::default(),
            played: Mutex::default(),
            reported: Mutex::new(Instant::now()),
            paths,
            http,
            auth,
            source,
            host,
        }))
    }

    pub fn state(&self) -> GameState {
        lock(&self.state).clone()
    }

    pub fn log_lines(&self) -> Vec<LogLine> {
        lock(&self.log).lines()
    }

    pub fn busy(&self) -> bool {
        lock(&self.stop).is_some()
    }

    fn installed_manifest(&self) -> Option<Manifest> {
        let data = std::fs::read(self.paths.root().join(INSTALLED_MANIFEST)).ok()?;
        Manifest::parse(&data).ok()
    }

    /// With updates off, what's installed stays in charge; otherwise the newest on this computer.
    pub fn manifest(&self) -> Result<Manifest> {
        let settings = Settings::load(&self.paths);
        let pinned = !settings.auto_update;
        match self.installed_manifest().filter(|_| pinned) {
            Some(installed) => Ok(installed),
            None => channel::cached(&self.paths, &self.source, settings.channel),
        }
    }

    /// The manifest to install. The channel is asked either way, to report its version.
    async fn wanted_manifest(&self, settings: &Settings) -> Result<Manifest> {
        let latest =
            channel::current(&self.http, &self.paths, &self.source, settings.channel).await?;
        self.update(|s| s.latest_version = latest.gooseify_version());
        match self.installed_manifest().filter(|_| !settings.auto_update) {
            Some(installed) => Ok(installed),
            None => Ok(latest),
        }
    }

    fn update(&self, change: impl FnOnce(&mut GameState)) {
        let mut state = lock(&self.state);
        change(&mut state);
        self.host.state(&state);
    }

    /// Moves to a phase, dropping what belonged to the last one.
    fn enter(&self, phase: Phase, step: Option<&str>, error: Option<AppError>) {
        self.update(|s| {
            s.phase = phase;
            s.step = step.map(str::to_owned);
            (s.done, s.total, s.started_at) = (None, None, None);
            s.error = error;
        });
    }

    fn begin(&self) -> Result<watch::Receiver<bool>> {
        let mut stop = lock(&self.stop);
        if stop.is_some() {
            return Err(AppError::busy());
        }
        let (sender, receiver) = watch::channel(false);
        *stop = Some(sender);
        Ok(receiver)
    }

    /// Nothing can start while this is held, such as during a launcher update.
    pub fn hold(&self) -> Result<Hold<'_>> {
        let stop = self.begin()?;
        Ok(Hold { game: self, stop })
    }

    /// Ends the current job: idle, or failed with its error.
    fn finish(&self, error: Option<AppError>) {
        *lock(&self.stop) = None;
        match error {
            Some(error) => self.enter(Phase::Failed, None, Some(error)),
            None => self.enter(Phase::Idle, None, None),
        }
    }

    pub fn stop(&self) {
        if let Some(stop) = lock(&self.stop).as_ref() {
            let _ = stop.send(true);
        }
    }

    async fn install(&self, settings: &Settings) -> Result<Installed> {
        let manifest = self.wanted_manifest(settings).await?;
        self.install_or_stay(&manifest).await
    }

    async fn install_or_stay(&self, manifest: &Manifest) -> Result<Installed> {
        // A release whose files can't all be had must not keep someone from the one that works.
        let before = self
            .installed_manifest()
            .filter(|m| m.sequence != manifest.sequence);
        let Some(before) = before else {
            return self.install_from(manifest, true).await;
        };
        let error = match self.install_from(manifest, false).await {
            Err(error) if error.is_network() => error,
            outcome => return outcome,
        };
        eprintln!("update: {error}");
        let Ok(mut installed) = self.install_from(&before, true).await else {
            return Err(error);
        };
        let version = installed.mod_version.clone().unwrap_or_default();
        self.warn(
            &mut installed,
            "The update didn't download",
            format!("You're playing {version} for now. It tries again the next time you play"),
        );
        Ok(installed)
    }

    /// Tells the player now, and the game's log later.
    fn warn(&self, installed: &mut Installed, title: &str, detail: String) {
        installed.warnings.push(format!("{title}. {detail}"));
        self.host.warning(&Warning {
            title: title.into(),
            detail,
        });
    }

    async fn install_from(&self, manifest: &Manifest, leave_out: bool) -> Result<Installed> {
        #[cfg(debug_assertions)]
        let local_mod = std::env::var_os("GOOSEIFY_MOD_JAR").map(Into::into);
        #[cfg(not(debug_assertions))]
        let local_mod = None;
        let mut installed = Installer {
            paths: &self.paths,
            http: &self.http,
            cache: self.cache.clone(),
            manifest,
            platform: self.platform,
            progress: self,
            local_mod,
            leave_out,
        }
        .run()
        .await?;
        let record = InstalledRecord {
            mod_version: installed.mod_version.clone(),
        };
        fsx::write_json(&self.paths.root().join("installed.json"), &record)?;
        fsx::write_json(&self.paths.root().join(INSTALLED_MANIFEST), manifest)?;
        self.update(|s| s.installed_version = record.mod_version);
        if !installed.left_out.is_empty() {
            let names = installed.left_out.join(", ");
            self.warn(
                &mut installed,
                "Some mods didn't download",
                format!("The game starts without {names}. It tries again the next time you play"),
            );
        }
        Ok(installed)
    }

    /// The game goes on as this player.
    pub(crate) fn plays_as(&self, session: Session) {
        lock(&self.played).push(session);
    }

    fn tokens(&self) -> Vec<String> {
        lock(&self.played).iter().map(|s| s.token.clone()).collect()
    }

    /// Tells the window what the game may have changed.
    pub(crate) fn accounts_changed(&self, accounts: &[Account]) {
        self.host.accounts(accounts);
    }

    async fn prepare(&self, server: Option<String>) -> Result<Ready> {
        let server = server.as_deref().map(server_address).transpose()?;
        let settings = Settings::load(&self.paths);
        // Signing in first: no point downloading for someone who can't play.
        let session = self.auth.session().await?;
        let installed = self.install(&settings).await?;
        self.enter(Phase::Launching, Some("Starting the game"), None);
        let args = Launch {
            installed: &installed,
            settings: &settings,
            session: &session,
            paths: &self.paths,
            platform: self.platform,
            server,
        }
        .arguments()?;
        // Without it the game is as good as ever, but keeps its account until it's closed.
        let link = Link::open()
            .await
            .inspect_err(|error| eprintln!("link: {error}"))
            .ok();
        Ok(Ready {
            link,
            installed,
            settings,
            session,
            args,
        })
    }

    /// Installs or updates what's missing, then starts the game. Returns once it has started.
    pub async fn play(self: &Arc<Self>, server: Option<String>) -> Result<()> {
        let mut stop = self.begin()?;
        self.enter(Phase::Checking, Some("Checking files"), None);
        let for_game = stop.clone();
        let outcome = tokio::select! {
            ready = self.prepare(server) => ready.and_then(|r| self.start(r, for_game)),
            _ = stop.wait_for(|s| *s) => Err(AppError::cancelled()),
        };
        match outcome {
            Ok(()) => Ok(()),
            Err(error) if error == AppError::cancelled() => {
                self.finish(None);
                Ok(())
            }
            Err(error) => {
                self.finish(Some(error.clone()));
                Err(error)
            }
        }
    }

    fn start(self: &Arc<Self>, ready: Ready, stop: watch::Receiver<bool>) -> Result<()> {
        let game = self.paths.game();
        std::fs::create_dir_all(&game)?;
        std::fs::create_dir_all(self.paths.logs())?;
        let file = std::fs::File::create(self.paths.logs().join("game.log"))?;
        lock(&self.log).clear();
        lock(&self.played).clear();
        let name = ready.session.name.clone();
        self.plays_as(ready.session);
        let mut output = Output {
            game: self.clone(),
            file: std::io::LineWriter::new(file),
            level: Level::Info,
            opened: false,
            after: ready.settings.after_launch,
        };
        let mut notes = ready.installed.warnings.clone();
        notes.push(format!("Starting Minecraft as {}", name));
        output.take(
            notes
                .into_iter()
                .map(|n| format!("[launcher/WARN]: {n}"))
                .collect(),
        );
        let started = SystemTime::now();
        let mut child = process::spawn(&ready.installed.java, &ready.args, &game)?;
        let this = self.clone();
        tokio::spawn(async move {
            let invitation = ready.link.as_ref().and_then(|l| l.invitation().ok());
            process::tell(&mut child, &invitation.unwrap_or_default()).await;
            let serving = ready
                .link
                .map(|l| tokio::spawn(l.serve(this.clone(), commands::browse)));
            let exit = process::watch(child, stop, |lines| output.take(lines)).await;
            if let Some(serving) = serving {
                serving.abort();
            }
            crash::scrub(&this.paths.game(), &this.tokens());
            let error = match exit {
                Ok(exit) => this.judge(&exit, started),
                Err(error) => Some(error),
            };
            let failed = error.is_some();
            this.finish(error);
            this.host.game_closed(output.after, failed);
        });
        Ok(())
    }

    /// A crash is a bad exit code or a new crash report, unless the player stopped the game.
    fn judge(&self, exit: &process::Exit, started: SystemTime) -> Option<AppError> {
        let report = crash::newest_report(&self.paths.game(), started);
        if exit.stopped || (exit.status.success() && report.is_none()) {
            return None;
        }
        let log = lock(&self.log).text();
        let written = report
            .as_ref()
            .and_then(|p| std::fs::read(p).ok())
            .map(|d| String::from_utf8_lossy(&d).into_owned());
        let diagnosis = crash::diagnose(&format!("{}\n{log}", written.unwrap_or_default()));
        let ending = ending::describe(exit.status);
        let notes = ending::windows_notes(Duration::ZERO);
        let ended = ending::cause(&ending, &notes);
        // With no report, what Windows says of the crash is worth more than an old line in the log.
        let cause = if report.is_none() && !notes.is_empty() {
            ended.or(diagnosis.cause)
        } else {
            diagnosis.cause.or(ended)
        };
        let detail = cause
            .clone()
            .unwrap_or_else(|| "Copy the crash report and open an issue".into());
        let record = CrashRecord {
            summary: Summary {
                at: millis(),
                cause,
                r#mod: diagnosis.r#mod,
            },
            report: report.map(|p| p.to_string_lossy().into_owned()),
            log,
            ending,
            lasted: ending::lasted(started.elapsed().unwrap_or_default()),
            notes,
        };
        if let Err(error) = fsx::write_json(&self.paths.logs().join("last-crash.json"), &record) {
            eprintln!("crash record: {error}");
        }
        Some(AppError::new("crash", "The game crashed", detail))
    }

    fn crash_record(&self) -> Option<CrashRecord> {
        let data = std::fs::read(self.paths.logs().join("last-crash.json")).ok()?;
        serde_json::from_slice(&data).ok()
    }

    pub fn last_crash(&self) -> Option<Summary> {
        self.crash_record().map(|r| r.summary)
    }

    pub fn crash_report(&self) -> Result<String> {
        let record = self.crash_record().ok_or_else(|| {
            AppError::unknown(
                "There is no crash report",
                "It appears after the game crashes",
            )
        })?;
        let report = record.report.and_then(|p| std::fs::read(p).ok());
        let report = report.map(|d| String::from_utf8_lossy(&d).into_owned());
        let settings = Settings::load(&self.paths);
        let mut text = format!(
            "Gooseify {} on {}, {} MB, extra Java arguments: {}\n",
            env!("CARGO_PKG_VERSION"),
            self.platform.key(),
            settings.memory_mb,
            Some(settings.jvm_args.as_str())
                .filter(|a| !a.is_empty())
                .unwrap_or("none"),
        );
        if !record.ending.is_empty() {
            text += &format!(
                "The game ran for {} and ended with {}\n",
                record.lasted, record.ending
            );
        }
        text += &format!(
            "\n{}\n",
            report
                .as_deref()
                .unwrap_or("Neither Minecraft nor Java wrote a crash report")
        );
        if cfg!(windows) {
            let ago = Duration::from_millis(millis().saturating_sub(record.summary.at));
            let notes = Some(record.notes)
                .filter(|n| !n.is_empty())
                .unwrap_or_else(|| ending::windows_notes(ago));
            let notes = Some(notes.as_str())
                .filter(|n| !n.is_empty())
                .unwrap_or("Nothing");
            text += &format!("\n--- what Windows noted ---\n{notes}\n");
        }
        text += &format!("\n--- game log ---\n{}", record.log);
        let mut names: Vec<String> = self.auth.accounts().into_iter().map(|a| a.name).collect();
        names.extend(lock(&self.played).iter().map(|s| s.name.clone()));
        names.extend(
            std::env::var("USER")
                .or_else(|_| std::env::var("USERNAME"))
                .ok(),
        );
        let private = Private {
            home: dirs::home_dir().map(|h| h.to_string_lossy().into_owned()),
            names,
        };
        Ok(crash::sanitize(&text, &private))
    }

    /// Reads every file again and downloads what's wrong.
    pub async fn repair(&self) -> Result<()> {
        let mut stop = self.begin()?;
        self.enter(Phase::Checking, Some("Checking files"), None);
        let work = async {
            self.cache.clear();
            for folder in [self.paths.java(), self.paths.natives()] {
                match tokio::fs::remove_dir_all(folder).await {
                    Err(e) if e.kind() != std::io::ErrorKind::NotFound => return Err(e.into()),
                    _ => {}
                }
            }
            self.install(&Settings::load(&self.paths)).await.map(drop)
        };
        let outcome = tokio::select! {
            done = work => done,
            _ = stop.wait_for(|s| *s) => Ok(()),
        };
        self.finish(outcome.clone().err());
        outcome
    }
}

#[cfg(test)]
mod tests;

struct Ready {
    link: Option<Link>,
    installed: Installed,
    settings: Settings,
    session: Session,
    args: Vec<std::ffi::OsString>,
}

/// Where the game's lines go: the file, the buffer and the interface, all cleaned first.
struct Output {
    game: Arc<Game>,
    file: std::io::LineWriter<std::fs::File>,
    level: Level,
    opened: bool,
    after: AfterLaunch,
}

impl Output {
    fn take(&mut self, raw: Vec<String>) {
        let mut opened = false;
        let secrets = self.game.tokens();
        let lines: Vec<LogLine> = raw
            .iter()
            .map(|text| {
                let line = LogLine::new(redact(text, &secrets), self.level);
                self.level = line.level;
                opened |= OPENED.iter().any(|mark| line.text.contains(mark));
                line
            })
            .collect();
        {
            let mut log = lock(&self.game.log);
            for line in &lines {
                // A full disk must not end the game.
                let _ = writeln!(self.file, "{}", line.text);
                log.push(line.clone());
            }
        }
        self.game.host.log(&lines);
        if opened && !self.opened {
            self.opened = true;
            self.game.enter(Phase::Running, None, None);
            self.game.update(|s| s.started_at = Some(millis()));
            self.game.host.game_opened(self.after);
        }
    }
}

impl Progress for Game {
    fn checking(&self, step: &str) {
        self.enter(Phase::Checking, Some(step), None);
    }

    fn downloading(&self, step: &str, done: u64, total: u64) {
        {
            let mut reported = lock(&self.reported);
            if done != 0 && done != total && reported.elapsed() < PROGRESS_EVERY {
                return;
            }
            *reported = Instant::now();
        }
        self.update(|s| {
            s.phase = Phase::Downloading;
            s.step = Some(step.to_owned());
            (s.done, s.total) = (Some(done), Some(total));
        });
    }
}
