//! The three platforms Gooseify ships for.

use crate::error::{AppError, Result};

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Platform {
    MacArm64,
    MacX64,
    WindowsX64,
}

impl Platform {
    pub fn current() -> Result<Self> {
        match (std::env::consts::OS, std::env::consts::ARCH) {
            ("macos", "aarch64") => Ok(Self::MacArm64),
            ("macos", _) => Ok(Self::MacX64),
            ("windows", "x86_64" | "aarch64") => Ok(Self::WindowsX64),
            _ => Err(AppError::unknown(
                "This computer isn't supported",
                "Gooseify runs on macOS and 64-bit Windows",
            )),
        }
    }

    pub fn key(self) -> &'static str {
        match self {
            Self::MacArm64 => "macos-arm64",
            Self::MacX64 => "macos-x64",
            Self::WindowsX64 => "windows-x64",
        }
    }

    /// The name Mojang's library rules use.
    pub fn mojang_os(self) -> &'static str {
        match self {
            Self::MacArm64 | Self::MacX64 => "osx",
            Self::WindowsX64 => "windows",
        }
    }

    pub fn is_mac(self) -> bool {
        matches!(self, Self::MacArm64 | Self::MacX64)
    }
}
