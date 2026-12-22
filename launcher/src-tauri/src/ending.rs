//! How the game's process ended, for when neither Minecraft nor Java wrote down why.

use std::process::ExitStatus;
use std::time::Duration;

/// Code that another program put into the game can bring Java down too, and it may leave no file name.
pub const JAVA_CRASHED: &str = "Java itself crashed. If another program was hooked into the game, such as an overlay, play without it. If not, copy the crash report and open an issue";

/// `code 0xC0000409`, `signal 9`, `code 1`.
pub fn describe(status: ExitStatus) -> String {
    #[cfg(unix)]
    if let Some(signal) = std::os::unix::process::ExitStatusExt::signal(&status) {
        return format!("signal {signal}");
    }
    match status.code() {
        // Windows's own codes are only known by their hexadecimal form.
        Some(code) if !(0..=0xFFFF).contains(&code) && cfg!(windows) => {
            format!("code {code:#010X}").replace("0X", "0x")
        }
        Some(code) => format!("code {code}"),
        None => "no code".into(),
    }
}

/// What an ending and Windows's notes on it mean. Most endings say nothing.
pub fn cause(ending: &str, notes: &str) -> Option<String> {
    if let Some(file) = file_at_fault(notes) {
        let name = file.to_lowercase();
        let driver = ["nvoglv", "nvwgf", "atio", "atig", "amdxx", "ig"];
        return Some(if driver.iter().any(|d| name.starts_with(d)) {
            "The graphics driver crashed. Update your graphics driver".into()
        } else if name == "jvm.dll" {
            JAVA_CRASHED.into()
        } else {
            format!("{file} crashed the game. Copy the crash report and open an issue")
        });
    }
    let known = match ending {
        "code 0xC0000005" | "code 0xC0000409" | "code 0xC0000374" => {
            "Something outside Minecraft's own code crashed. Copy the crash report and open an issue"
        }
        "code 0xC0000017" | "code 0xC000012D" => {
            "Windows ran out of memory. Close other programs, or lower the game's memory in Settings"
        }
        "code 0xCFFFFFFF" => "The game stopped responding and Windows closed it",
        "signal 9" => "The game was forced to close, by you or because the computer ran out of memory",
        _ => return None,
    };
    Some(known.into())
}

/// The first library a crash note names. The words around it are in Windows's language.
fn file_at_fault(notes: &str) -> Option<&str> {
    notes
        .split([' ', ',', '\n', '\t'])
        .find(|word| word.to_lowercase().ends_with(".dll") && !word.contains('\\'))
}

pub fn lasted(time: Duration) -> String {
    let s = time.as_secs();
    if s < 60 {
        format!("{s} s")
    } else {
        format!("{} min {} s", s / 60, s % 60)
    }
}

/// Windows keeps a note of every program that crashes, with the file at fault, and of graphics driver resets.
/// `ago` is how long ago the game ended.
#[cfg(windows)]
pub fn windows_notes(ago: Duration) -> String {
    let programs = "@Name='Application Error' or @Name='Application Hang'";
    let graphics = "@Name='Display' or @Name='nvlddmkm' or @Name='amdkmdag' or @Name='amdwddmg' or @Name='igfx'";
    let programs = query("Application", programs, ago).unwrap_or_default();
    let graphics = query("System", graphics, ago).unwrap_or_default();
    // Other programs' crashes are nobody's business.
    let ours = programs
        .into_iter()
        .filter(|note| note.to_lowercase().contains("java"));
    ours.chain(graphics).collect::<Vec<_>>().join("\n")
}

#[cfg(not(windows))]
pub fn windows_notes(_ago: Duration) -> String {
    String::new()
}

#[cfg(windows)]
fn query(log: &str, providers: &str, ago: Duration) -> Option<Vec<String>> {
    use std::os::windows::process::CommandExt;

    const CREATE_NO_WINDOW: u32 = 0x0800_0000;
    let ago = ago.as_millis();
    let (newest, oldest) = (ago.saturating_sub(120_000), ago + 60_000);
    let filter = format!(
        "*[System[Provider[{providers}] and TimeCreated[timediff(@SystemTime) >= {newest} and timediff(@SystemTime) <= {oldest}]]]"
    );
    let output = std::process::Command::new("wevtutil")
        .args([
            "qe",
            log,
            &format!("/q:{filter}"),
            "/f:text",
            "/rd:true",
            "/c:8",
        ])
        .creation_flags(CREATE_NO_WINDOW)
        .output()
        .ok()?;
    output
        .status
        .success()
        .then(|| notes(&String::from_utf8_lossy(&output.stdout)))
}

/// One text for each `Event[0]:` block.
#[cfg(any(windows, test))]
fn notes(text: &str) -> Vec<String> {
    text.split("Event[")
        .skip(1)
        .map(|note| {
            let lines = note.lines().skip(1).map(str::trim_end);
            lines
                .filter(|l| !l.trim().is_empty())
                .collect::<Vec<_>>()
                .join("\n")
        })
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[cfg(unix)]
    #[test]
    fn endings_on_a_mac() {
        use std::os::unix::process::ExitStatusExt;
        assert_eq!(describe(ExitStatus::from_raw(3 << 8)), "code 3");
        assert_eq!(describe(ExitStatus::from_raw(9)), "signal 9");
        assert!(cause("signal 9", "").is_some() && cause("code 3", "").is_none());
    }

    #[cfg(windows)]
    #[test]
    fn endings_on_windows() {
        use std::os::windows::process::ExitStatusExt;
        assert_eq!(describe(ExitStatus::from_raw(1)), "code 1");
        let ending = describe(ExitStatus::from_raw(0xC000_0409));
        assert_eq!(ending, "code 0xC0000409");
        assert!(cause(&ending, "").is_some());
        // An empty answer is fine; a refused query isn't.
        assert!(query("Application", "@Name='Application Error'", Duration::ZERO).is_some());
        assert!(query(
            "System",
            "@Name='Display' or @Name='nvlddmkm'",
            Duration::from_secs(300)
        )
        .is_some());
    }

    #[test]
    fn the_file_at_fault_is_named() {
        let told = |file: &str| {
            let note = format!("  Faulting application name: javaw.exe, version: 25.0.5.1, time stamp: 0x0457c000\n  Faulting module name: {file}, version: 25.0.5.1\n  Faulting module path: C:\\a b\\bin\\other.dll");
            cause("code 0xC0000005", &note).unwrap()
        };
        assert!(told("jvm.dll").starts_with("Java itself"));
        assert!(told("nvoglv64.dll").contains("graphics driver"));
        assert!(told("SDL3.dll").starts_with("SDL3.dll crashed"));
        assert!(told("unknown").starts_with("Something outside"));
    }

    #[test]
    fn windows_events_are_split() {
        let text = "Event[0]:\r\n  Log Name: Application\r\n\r\n  Faulting module name: nvoglv64.dll\r\n\r\nEvent[1]:\r\n  Level: Error\r\n";
        assert_eq!(
            notes(text),
            [
                "  Log Name: Application\n  Faulting module name: nvoglv64.dll",
                "  Level: Error"
            ]
        );
        assert!(notes("").is_empty());
    }

    #[test]
    fn times_are_short() {
        assert_eq!(lasted(Duration::from_secs(59)), "59 s");
        assert_eq!(lasted(Duration::from_secs(579)), "9 min 39 s");
    }
}
