//! The game's output: secrets removed, the last lines kept.

use std::collections::VecDeque;
use std::sync::LazyLock;

use regex::Regex;
use serde::Serialize;

pub const KEPT_LINES: usize = 2000;

#[derive(Debug, Clone, Copy, Serialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum Level {
    Info,
    Warn,
    Error,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct LogLine {
    pub level: Level,
    pub text: String,
}

fn pattern(text: &str) -> Regex {
    #[allow(clippy::unwrap_used)] // Fixed patterns, covered by the tests.
    Regex::new(text).unwrap()
}

static SECRETS: LazyLock<[(Regex, &str); 3]> = LazyLock::new(|| {
    [
        (pattern(r"(Session ID is )[^)\s]+"), "${1}hidden"),
        (pattern(r"(--accessToken[ =,]+)[^\s,\]]+"), "${1}hidden"),
        (
            pattern(r"eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+"),
            "hidden",
        ),
    ]
});

/// Removes `known` secrets and anything shaped like a sign-in token.
pub fn redact(line: &str, known: &[String]) -> String {
    let mut text = line.to_owned();
    for secret in known.iter().filter(|s| s.len() >= 8) {
        text = text.replace(secret.as_str(), "hidden");
    }
    for (regex, replacement) in SECRETS.iter() {
        text = regex.replace_all(&text, *replacement).into_owned();
    }
    text
}

impl LogLine {
    pub fn new(text: String, previous: Level) -> Self {
        let level = if text.contains("/ERROR]") || text.contains("/FATAL]") {
            Level::Error
        } else if text.contains("/WARN]") {
            Level::Warn
        } else if text.starts_with(['\t', ' ']) || text.starts_with("Caused by") {
            previous
        } else if text.starts_with("Exception in thread") || text.starts_with("Error: ") {
            Level::Error
        } else {
            Level::Info
        };
        Self { level, text }
    }
}

#[derive(Debug, Default)]
pub struct LogBuffer {
    lines: VecDeque<LogLine>,
}

impl LogBuffer {
    pub fn push(&mut self, line: LogLine) {
        if self.lines.len() == KEPT_LINES {
            self.lines.pop_front();
        }
        self.lines.push_back(line);
    }

    pub fn clear(&mut self) {
        self.lines.clear();
    }

    pub fn lines(&self) -> Vec<LogLine> {
        self.lines.iter().cloned().collect()
    }

    pub fn text(&self) -> String {
        let lines: Vec<&str> = self.lines.iter().map(|l| l.text.as_str()).collect();
        lines.join("\n")
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn tokens_never_survive_in_any_form() {
        let token = "eyJraWQiOiJhYmMifQ.eyJzdWIiOiJ4In0.c2lnbmF0dXJl".to_owned();
        let known = vec!["plain-secret-value".to_owned()];
        for line in [
            format!("(Session ID is token:{token}:0123)"),
            format!("args: [--accessToken, {token}]"),
            "--accessToken abc123".to_owned(),
            "header plain-secret-value".to_owned(),
        ] {
            let clean = redact(&line, &known);
            assert!(
                !clean.contains("eyJ") && !clean.contains("abc123"),
                "{clean}"
            );
            assert!(!clean.contains("plain-secret-value"), "{clean}");
        }
        assert_eq!(redact("Setting user: Goose", &known), "Setting user: Goose");
    }

    #[test]
    fn the_buffer_keeps_the_last_lines_and_their_levels() {
        let mut buffer = LogBuffer::default();
        for i in 0..KEPT_LINES + 5 {
            buffer.push(LogLine::new(format!("{i}"), Level::Info));
        }
        assert_eq!(buffer.lines().len(), KEPT_LINES);
        assert_eq!(buffer.lines()[0].text, "5");
        let error = LogLine::new("[12:00:00] [main/ERROR]: no".into(), Level::Info);
        assert_eq!(
            LogLine::new("\tat a.b".into(), error.level).level,
            Level::Error
        );
    }
}
