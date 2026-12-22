//! What most likely went wrong, and a report that's safe to share.

use std::path::{Path, PathBuf};
use std::sync::LazyLock;
use std::time::SystemTime;

use regex::Regex;
use serde::{Deserialize, Serialize};

use crate::fsx;
use crate::gamelog::redact;

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct Summary {
    /// Unix milliseconds.
    pub at: u64,
    pub cause: Option<String>,
    pub r#mod: Option<String>,
}

#[derive(Debug, Default, PartialEq, Eq)]
pub struct Diagnosis {
    pub cause: Option<String>,
    pub r#mod: Option<String>,
}

/// First match wins, so the more exact causes come first.
const RULES: &[(&str, &str)] = &[
    (
        r"OutOfMemoryError|Out of Memory Error",
        "The game ran out of memory. Give it more in Settings, or remove large resource packs",
    ),
    (
        r"Could not reserve enough space|Invalid maximum heap size|insufficient memory for the Java Runtime",
        "Java couldn't get the memory it was given. Lower the memory in Settings",
    ),
    (
        r"Unrecognized (VM )?option|Could not create the Java Virtual Machine|Multiple garbage collectors",
        "Java refused one of the extra Java arguments. Clear them in Settings",
    ),
    (
        r"incompatible architecture|wrong ELF class|Can't load .*(IA 32|AMD 64|ARM)",
        "A native library is for another kind of processor. Use Repair in settings",
    ),
    (
        r"(?i)duplicate mods?( with| found)|DuplicateModsError",
        "The same mod is installed twice. Remove the copy you added",
    ),
    (
        r"Incompatible mods? (set|found)|ModResolutionException|requires .* of mod .* which is missing",
        "Two mods don't work together or one needs another. Remove the mod you added last",
    ),
    (
        r"Mixin(Apply|Transformer)Error|InvalidMixinException|Mixin apply for mod .* failed|InjectionError",
        "A mod couldn't change the game, usually because it clashes with another. Turn it off",
    ),
    (
        r"NoSuchMethodError|NoSuchFieldError|NoClassDefFoundError|AbstractMethodError",
        "A mod was made for another version of the game or of a library. Turn off mods you added",
    ),
    (
        r"(?i)pixel format not accelerated|failed to create (the )?(window|display)|GLFW error 65542|no suitable GL|OpenGL .* not supported",
        "The graphics driver couldn't open the game. Update your graphics driver",
    ),
    (
        // Only the frame at fault: Java's file also lists every library in use, always with a driver among them.
        r"(?i)#\s+C\s+\[(nvoglv|atio|atig|ig\w+\.dll|AppleMetalOpenGLRenderer|GLEngine)",
        "The graphics driver crashed. Update your graphics driver",
    ),
    (
        r"Unable to fit: |StitcherException|Maybe try a lower ?resolution resourcepack",
        "A resource pack is too large for this computer. Use a smaller one",
    ),
    (
        r"No space left on device|not enough space on the disk",
        "The disk is full. Free some space, then try again",
    ),
    (
        r"A fatal error has been detected by the Java Runtime",
        crate::ending::JAVA_CRASHED,
    ),
];

static COMPILED: LazyLock<Vec<(Regex, &str)>> = LazyLock::new(|| {
    RULES
        .iter()
        .filter_map(|(pattern, cause)| Some((Regex::new(pattern).ok()?, *cause)))
        .collect()
});

static MOD_HINTS: LazyLock<Vec<Regex>> = LazyLock::new(|| {
    [
        r"Mixin apply for mod ([a-z0-9_-]+) failed",
        r"from mod ([a-z0-9_-]+)[ )\]:]",
        r"Mod '[^']*' \(([a-z0-9_-]+)\)",
        r"\b([a-z0-9_-]+)\.mixins(?:\.[a-z]+)?\.json",
        r"handler\$[a-z0-9]+\$([a-z0-9_-]+)\$",
    ]
    .iter()
    .filter_map(|p| Regex::new(p).ok())
    .collect()
});

pub fn diagnose(text: &str) -> Diagnosis {
    let Some((regex, cause)) = COMPILED.iter().find(|(r, _)| r.is_match(text)) else {
        return Diagnosis::default();
    };
    // A mod is only named for causes a mod can have, from the text at and after the failure.
    let blames_mods = cause.contains("mod");
    let from = regex
        .find(text)
        .map_or(0, |m| text[..m.start()].rfind('\n').unwrap_or(0));
    let r#mod = blames_mods
        .then(|| {
            MOD_HINTS.iter().find_map(|hint| {
                hint.captures_iter(&text[from..])
                    .map(|c| c[1].to_owned())
                    .find(|id| id != "minecraft" && id != "fabricloader")
            })
        })
        .flatten();
    Diagnosis {
        cause: Some((*cause).to_owned()),
        r#mod,
    }
}

/// Java can write a memory dump beside its log, under the same name.
fn java_error_log(name: &str) -> bool {
    name.starts_with("hs_err_pid") && name.ends_with(".log")
}

/// Java's own error files repeat the command line, and with it the sign-in token. Players share them.
pub fn scrub(game: &Path, secrets: &[String]) {
    for entry in std::fs::read_dir(game).into_iter().flatten().flatten() {
        if !java_error_log(&entry.file_name().to_string_lossy()) {
            continue;
        }
        let Ok(data) = std::fs::read(entry.path()) else {
            continue;
        };
        let text = String::from_utf8_lossy(&data);
        let clean: String = text
            .lines()
            .flat_map(|line| [redact(line, secrets), "\n".to_owned()])
            .collect();
        if clean != text {
            if let Err(error) = fsx::atomic_write(&entry.path(), clean.as_bytes()) {
                eprintln!("java error file: {error}");
            }
        }
    }
}

/// The newest crash report or Java error file written since `since`.
pub fn newest_report(game: &Path, since: SystemTime) -> Option<PathBuf> {
    let in_folder = |dir: PathBuf, keep: fn(&str) -> bool| {
        std::fs::read_dir(dir)
            .into_iter()
            .flatten()
            .filter_map(move |e| {
                let entry = e.ok()?;
                if !keep(&entry.file_name().to_string_lossy()) {
                    return None;
                }
                let modified = entry.metadata().ok()?.modified().ok()?;
                (modified >= since).then(|| (modified, entry.path()))
            })
    };
    in_folder(game.join("crash-reports"), |n| n.ends_with(".txt"))
        .chain(in_folder(game.to_path_buf(), java_error_log))
        .max_by_key(|(time, _)| *time)
        .map(|(_, path)| path)
}

/// Who must not appear in a shared report.
#[derive(Debug, Default)]
pub struct Private {
    pub home: Option<String>,
    pub names: Vec<String>,
}

static ADDRESS_PATH: LazyLock<Option<Regex>> =
    LazyLock::new(|| Regex::new(r"(?i)([/\\](?:Users|home)[/\\])[^/\\\s:;]+").ok());

/// Leaves out chat, but says when there was some: the last line may be the only sign of how long the game ran on.
/// A message can have several lines, of which only the first is marked.
fn without_chat(text: &str) -> Vec<String> {
    let mut kept = Vec::new();
    let (mut chat, mut time) = (0, "");
    for line in text.lines().chain(["["]) {
        if line.contains("[CHAT]") {
            chat += 1;
            time = line.split(' ').next().unwrap_or_default();
            continue;
        }
        let starts = ["[", "#", "\t", "Exception", "Caused by"];
        if chat > 0 && !starts.iter().any(|s| line.starts_with(s)) {
            continue;
        }
        if chat > 0 {
            let messages = if chat == 1 { "message" } else { "messages" };
            kept.push(format!("{time} ({chat} chat {messages} left out)"));
            chat = 0;
        }
        kept.push(line.to_owned());
    }
    kept.pop();
    kept
}

/// Chat is left out; paths, names and tokens are blanked.
pub fn sanitize(text: &str, private: &Private) -> String {
    let lines: Vec<String> = without_chat(text)
        .iter()
        .map(|line| {
            let mut line = redact(line, &[]);
            if let Some(home) = private.home.as_ref().filter(|h| h.len() > 1) {
                line = line.replace(home.as_str(), "~");
                line = line.replace(&home.replace('\\', "/"), "~");
            }
            if let Some(regex) = ADDRESS_PATH.as_ref() {
                line = regex.replace_all(&line, "${1}player").into_owned();
            }
            for name in private.names.iter().filter(|n| n.len() >= 3) {
                line = line.replace(name.as_str(), "player");
            }
            line
        })
        .collect();
    lines.join("\n")
}

#[cfg(test)]
mod tests {
    use super::*;

    fn cause(text: &str) -> String {
        diagnose(text).cause.unwrap_or_default()
    }

    #[test]
    fn common_failures_are_named() {
        assert!(cause("java.lang.OutOfMemoryError: Java heap space").contains("memory"));
        assert!(cause("Error: Unrecognized VM option 'UseFoo'").contains("arguments"));
        assert!(cause(
            "UnsatisfiedLinkError: x.dylib: (mach-o file, but is an incompatible architecture)"
        )
        .contains("processor"));
        assert!(cause("org.lwjgl.LWJGLException: Pixel format not accelerated").contains("driver"));
        assert!(
            cause("# A fatal error has been detected\n# C  [nvoglv64.dll+0x1]").contains("driver")
        );
        let java = "# A fatal error has been detected by the Java Runtime Environment:\n# EXCEPTION_ACCESS_VIOLATION\n# V  [jvm.dll+0x266470]\nDynamic libraries:\nnvoglv64.dll";
        assert!(cause(java).starts_with("Java itself"));
        assert_eq!(diagnose("all is well"), Diagnosis::default());
    }

    #[test]
    fn the_token_is_wiped_from_javas_error_file_and_dumps_are_not_reports() {
        let dir = tempfile::tempdir().unwrap();
        let log = dir.path().join("hs_err_pid7.log");
        std::fs::write(&log, "java_command: Main --accessToken abcdefgh1234\nend\n").unwrap();
        std::fs::write(dir.path().join("hs_err_pid7.mdmp"), b"\0abcdefgh1234").unwrap();
        scrub(dir.path(), &["abcdefgh1234".into()]);
        let text = std::fs::read_to_string(&log).unwrap();
        assert!(!text.contains("abcdefgh1234") && text.ends_with("end\n"));
        assert_eq!(newest_report(dir.path(), SystemTime::UNIX_EPOCH), Some(log));
    }

    #[test]
    fn a_mixin_conflict_names_the_mod() {
        let log = "[main/INFO]: from mod pylon ok\n[main/ERROR]: Mixin apply for mod zoomify failed zoomify.mixins.json:GameMixin\nMixinApplyError";
        let found = diagnose(log);
        assert_eq!(found.r#mod.as_deref(), Some("zoomify"));
        assert!(found.cause.unwrap().contains("clashes"));
    }

    #[test]
    fn chat_leaves_only_its_time() {
        let log = "[16:00:01] [a/INFO]: one\n[16:00:02] [a/INFO]: [CHAT] ----\n  secret\n[16:00:09] [a/INFO]: [CHAT] hi\n# A fatal error\n#\n[16:00:10] [a/INFO]: [CHAT] bye\nsecret";
        assert_eq!(
            sanitize(log, &Private::default())
                .lines()
                .collect::<Vec<_>>(),
            [
                "[16:00:01] [a/INFO]: one",
                "[16:00:09] (2 chat messages left out)",
                "# A fatal error",
                "#",
                "[16:00:10] (1 chat message left out)",
            ]
        );
    }

    #[test]
    fn a_shared_report_has_no_names_paths_tokens_or_chat() {
        let private = Private {
            home: Some("/Users/casey".into()),
            names: vec!["GoosePlayer".into()],
        };
        let text = "at /Users/casey/x\nC:\\Users\\Someone\\y\n[CHAT] <a> hello\nSetting user: GoosePlayer\n(Session ID is token:abc:def)";
        let clean = sanitize(text, &private);
        for secret in ["casey", "Someone", "hello", "GoosePlayer", "abc"] {
            assert!(!clean.contains(secret), "{clean}");
        }
    }
}
