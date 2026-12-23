//! The Java runtime the game runs on.

use std::path::PathBuf;

use crate::archive;
use crate::download::Item;
use crate::error::{blocking, AppError, Result};
use crate::hash::Checksum;
use crate::manifest::JavaBuild;
use crate::paths::Paths;
use crate::platform::Platform;

/// A cancelled unpack keeps running to its end; the next one waits for it.
static UNPACKING: std::sync::Mutex<()> = std::sync::Mutex::new(());

pub struct Runtime {
    pub home: PathBuf,
    pub executable: PathBuf,
    /// The download that's needed when it isn't unpacked yet.
    pub archive: Item,
    marker: PathBuf,
    platform: Platform,
}

pub fn runtime(paths: &Paths, build: &JavaBuild, platform: Platform) -> Runtime {
    let home = paths
        .java()
        .join(format!("{}-{}", build.release, platform.key()));
    let executable = match platform {
        Platform::WindowsX64 => home.join("bin").join("javaw.exe"),
        _ => home.join("Contents").join("Home").join("bin").join("java"),
    };
    let name = if platform.is_mac() { "tar.gz" } else { "zip" };
    Runtime {
        marker: home.join(".complete"),
        archive: Item {
            url: build.url.clone(),
            mirror: None,
            path: paths.cache().join(format!("java.{name}")),
            checksum: Checksum::Sha256(build.sha256.clone()),
            size: build.size,
            optional: false,
        },
        home,
        executable,
        platform,
    }
}

impl Runtime {
    pub fn installed(&self) -> bool {
        self.executable.is_file()
            && std::fs::read_to_string(&self.marker)
                .is_ok_and(|hash| hash == self.archive.checksum.hex())
    }

    /// Unpacks the downloaded archive beside the final folder, then swaps it in.
    pub async fn unpack(&self) -> Result<()> {
        let (archive, home, marker) = (
            self.archive.path.clone(),
            self.home.clone(),
            self.marker.clone(),
        );
        let (hash, mac) = (
            self.archive.checksum.hex().to_owned(),
            self.platform.is_mac(),
        );
        blocking(move || {
            let _turn = UNPACKING
                .lock()
                .unwrap_or_else(std::sync::PoisonError::into_inner);
            if !archive.exists() {
                return Ok(()); // The earlier run finished the job.
            }
            let temp = crate::fsx::temp_path(&home);
            for old in [&temp, &home] {
                if old.exists() {
                    std::fs::remove_dir_all(old)?;
                }
            }
            let file = std::io::BufReader::new(std::fs::File::open(&archive)?);
            match mac {
                true => archive::untar_gz(file, &temp, 1)?,
                false => archive::unzip(file, &temp, 1, "")?,
            }
            std::fs::rename(&temp, &home)?;
            std::fs::write(&marker, hash)?;
            std::fs::remove_file(&archive)?;
            Ok(())
        })
        .await?;
        if self.installed() {
            return Ok(());
        }
        Err(AppError::new(
            "java",
            "Java didn't unpack correctly",
            "Use Repair in settings",
        ))
    }
}
