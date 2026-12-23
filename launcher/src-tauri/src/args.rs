//! The command line the game is started with.

use std::ffi::OsString;

use crate::error::{AppError, Result};
use crate::install::Installed;
use crate::paths::Paths;
use crate::platform::Platform;
use crate::settings::Settings;

/// Who is playing.
#[derive(Clone)]
pub struct Session {
    pub name: String,
    pub uuid: String,
    pub token: String,
    pub user_type: &'static str,
}

impl std::fmt::Debug for Session {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        write!(f, "Session({}, token hidden)", self.name)
    }
}

/// `host` or `host:port`, as typed for a server.
pub fn server_address(text: &str) -> Result<(String, Option<u16>)> {
    let invalid = || {
        AppError::unknown(
            "That server address isn't valid",
            "Use a name like mc.hypixel.net, with :port if it has one",
        )
    };
    let text = text.trim();
    let (host, port) = match text.rsplit_once(':') {
        Some((host, port)) => (host, Some(port.parse::<u16>().map_err(|_| invalid())?)),
        None => (text, None),
    };
    let plain = !host.is_empty()
        && host.len() <= 253
        && !host.starts_with('-')
        && host
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || ".-_".contains(c));
    if plain {
        Ok((host.to_owned(), port))
    } else {
        Err(invalid())
    }
}

/// Splits extra Java arguments on spaces, keeping quoted parts together.
pub fn split(text: &str) -> Vec<String> {
    let (mut words, mut word, mut quote) = (Vec::new(), String::new(), None);
    for c in text.chars() {
        match (quote, c) {
            (Some(q), _) if c == q => quote = None,
            (None, '"' | '\'') => quote = Some(c),
            (None, _) if c.is_whitespace() => {
                if !word.is_empty() {
                    words.push(std::mem::take(&mut word));
                }
            }
            _ => word.push(c),
        }
    }
    if !word.is_empty() {
        words.push(word);
    }
    words
}

pub struct Launch<'a> {
    pub installed: &'a Installed,
    pub settings: &'a Settings,
    pub session: &'a Session,
    pub paths: &'a Paths,
    pub platform: Platform,
    pub server: Option<(String, Option<u16>)>,
}

impl Launch<'_> {
    fn jvm(&self) -> Result<Vec<OsString>> {
        let user = split(&self.settings.jvm_args);
        let own_collector = user
            .iter()
            .any(|a| a.starts_with("-XX:+Use") && a.ends_with("GC"));
        let mut args: Vec<String> = vec![format!("-Xmx{}M", self.settings.memory_mb)];
        if self.platform.is_mac() {
            args.push("-XstartOnFirstThread".into());
        } else {
            // Graphics drivers recognise this text and use the fast GPU for the game.
            args.push("-XX:HeapDumpPath=MojangTricksIntelDriversForPerformance_javaw.exe_minecraft.exe.heapdump".into());
        }
        if !own_collector {
            args.push("-XX:+UseZGC".into());
        }
        args.extend(
            [
                "-XX:+UseCompactObjectHeaders",
                // A dump of the game's memory is of no use to players and holds their sign-in token.
                "-XX:-CreateCoredumpOnCrash",
                "--enable-native-access=ALL-UNNAMED",
                "--sun-misc-unsafe-memory-access=allow",
                "-Djava.awt.headless=true",
                "-Dfile.encoding=UTF-8",
                "-Dstdout.encoding=UTF-8",
                "-Dminecraft.launcher.brand=gooseify",
            ]
            .map(String::from),
        );
        args.extend(self.installed.loader_jvm_args.clone());
        args.extend(user);
        let mut args: Vec<OsString> = args.into_iter().map(OsString::from).collect();
        args.push(path_arg("-Djava.library.path=", &self.installed.natives));
        args.push(path_arg(
            "-Dlog4j.configurationFile=",
            &self.installed.log_config,
        ));
        args.push("-cp".into());
        args.push(
            std::env::join_paths(&self.installed.classpath).map_err(|_| {
                AppError::new(
                    "disk",
                    "The data folder's path can't be used",
                    "Set GOOSEIFY_DATA to a folder without : or ; in its name",
                )
            })?,
        );
        Ok(args)
    }

    fn placeholder(&self, word: &str) -> OsString {
        let installed = self.installed;
        match word {
            "${auth_player_name}" => self.session.name.clone().into(),
            "${auth_uuid}" => self.session.uuid.clone().into(),
            "${auth_access_token}" => self.session.token.clone().into(),
            "${user_type}" => self.session.user_type.into(),
            "${user_properties}" => "{}".into(),
            "${version_name}" => installed.minecraft_version.clone().into(),
            "${assets_index_name}" => installed.asset_index.clone().into(),
            "${game_directory}" => self.paths.game().into(),
            "${assets_root}" => installed.assets.clone().into(),
            other => other.into(),
        }
    }

    fn game(&self) -> Vec<OsString> {
        let mut args: Vec<OsString> = self
            .installed
            .game_arguments
            .split_whitespace()
            .map(|word| self.placeholder(word))
            .collect();
        let mut push = |name: &str, value: String| args.extend([name.into(), value.into()]);
        push("--width", self.settings.width.to_string());
        push("--height", self.settings.height.to_string());
        if let Some((host, port)) = &self.server {
            push("--server", host.clone());
            push("--port", port.unwrap_or(25565).to_string());
        }
        if self.settings.fullscreen {
            args.push("--fullscreen".into());
        }
        args
    }

    /// Everything after the Java executable. Holds the access token: never log it.
    pub fn arguments(&self) -> Result<Vec<OsString>> {
        let mut args = self.jvm()?;
        args.push(self.installed.main_class.clone().into());
        args.extend(self.game());
        Ok(args)
    }
}

fn path_arg(prefix: &str, path: &std::path::Path) -> OsString {
    let mut arg = OsString::from(prefix);
    arg.push(path);
    arg
}

#[cfg(test)]
mod tests {
    use super::*;

    fn installed() -> Installed {
        Installed {
            java: "java".into(),
            classpath: vec!["a.jar".into(), "b.jar".into()],
            main_class: "Main".into(),
            loader_jvm_args: vec!["-Dloader=1".into()],
            game_arguments: "--username ${auth_player_name} --accessToken ${auth_access_token} --gameDir ${game_directory}".into(),
            asset_index: "1.8".into(),
            assets: "assets".into(),
            natives: "natives".into(),
            log_config: "log.xml".into(),
            minecraft_version: "1.8.9".into(),
            mod_version: None,
            warnings: Vec::new(),
            left_out: Vec::new(),
        }
    }

    fn arguments(platform: Platform, jvm: &str, server: Option<&str>) -> Vec<String> {
        let settings = Settings {
            jvm_args: jvm.into(),
            fullscreen: true,
            ..Settings::defaults(16_384)
        };
        let session = Session {
            name: "Goose".into(),
            uuid: "u".into(),
            token: "secret".into(),
            user_type: "msa",
        };
        let installed = installed();
        let launch = Launch {
            installed: &installed,
            settings: &settings,
            session: &session,
            paths: &Paths::new("/d with space".into()),
            platform,
            server: server.map(|s| server_address(s).unwrap()),
        };
        let args = launch.arguments().unwrap();
        args.iter()
            .map(|a| a.to_string_lossy().into_owned())
            .collect()
    }

    #[test]
    fn mac_and_windows_get_their_own_flags() {
        let mac = arguments(Platform::MacArm64, "", None);
        assert!(mac.contains(&"-XstartOnFirstThread".to_owned()));
        assert!(mac.contains(&"-Xmx4096M".to_owned()) && mac.contains(&"-XX:+UseZGC".to_owned()));
        assert!(
            !arguments(Platform::WindowsX64, "", None).contains(&"-XstartOnFirstThread".to_owned())
        );
    }

    #[test]
    fn game_arguments_are_filled_in_after_the_main_class() {
        let args = arguments(
            Platform::MacArm64,
            "-Dx=\"a b\"",
            Some("mc.hypixel.net:25566"),
        );
        let main = args.iter().position(|a| a == "Main").unwrap();
        let game = &args[main + 1..];
        assert_eq!(
            &game[..4],
            ["--username", "Goose", "--accessToken", "secret"]
        );
        assert_eq!(game[5].replace('\\', "/"), "/d with space/game");
        let tail = [
            "--server",
            "mc.hypixel.net",
            "--port",
            "25566",
            "--fullscreen",
        ];
        assert!(game.ends_with(&tail.map(String::from)));
        assert!(args[..main].contains(&"-Dx=a b".to_owned()));
    }

    #[test]
    fn the_players_own_collector_replaces_ours() {
        let args = arguments(Platform::MacArm64, "-XX:+UseG1GC", None);
        assert!(!args.contains(&"-XX:+UseZGC".to_owned()));
    }

    #[test]
    fn server_addresses_cannot_smuggle_options() {
        for bad in ["", "-x", "a b", "host:port", "host:99999", "a;b"] {
            assert!(server_address(bad).is_err(), "{bad}");
        }
        assert_eq!(
            server_address(" hypixel.net ").unwrap(),
            ("hypixel.net".into(), None)
        );
    }
}
