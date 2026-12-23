//! Unpacking downloads without letting an entry write outside its folder.

use std::io::{Read, Seek};
use std::path::{Component, Path, PathBuf};

use crate::error::{AppError, Result};

fn unsafe_entry(name: &str) -> AppError {
    AppError::download(format!(
        "An archive contains an unsafe entry ({name}). It was not unpacked"
    ))
}

/// The entry's path below `strip` leading folders, or `None` for the stripped folders themselves.
fn entry_path(path: &Path, strip: usize) -> Result<Option<PathBuf>> {
    let mut parts = Vec::new();
    for component in path.components() {
        match component {
            Component::Normal(part) => parts.push(part),
            Component::CurDir => {}
            _ => return Err(unsafe_entry(&path.display().to_string())),
        }
    }
    Ok((parts.len() > strip).then(|| parts[strip..].iter().collect()))
}

/// Whether a link at `link` pointing to `target` stays inside the folder.
fn link_stays_inside(link: &Path, target: &Path) -> bool {
    let mut depth = link.components().count() as i64 - 1;
    target.components().all(|c| {
        match c {
            Component::Normal(_) => depth += 1,
            Component::ParentDir => depth -= 1,
            Component::CurDir => {}
            _ => return false,
        }
        depth >= 0
    })
}

fn write_file(path: &Path, from: &mut dyn Read, mode: Option<u32>) -> Result<()> {
    if let Some(parent) = path.parent() {
        std::fs::create_dir_all(parent)?;
    }
    let mut file = std::fs::File::create(path)?;
    std::io::copy(from, &mut file)?;
    #[cfg(unix)]
    if let Some(mode) = mode {
        use std::os::unix::fs::PermissionsExt;
        file.set_permissions(std::fs::Permissions::from_mode(mode & 0o755 | 0o600))?;
    }
    #[cfg(not(unix))]
    let _ = mode;
    Ok(())
}

/// Links are made after every file exists, so no file is ever written through one.
fn make_links(dest: &Path, links: &[(PathBuf, PathBuf)]) -> Result<()> {
    #[cfg(unix)]
    {
        for (link, target) in links {
            std::os::unix::fs::symlink(target, dest.join(link))?;
        }
        let root = dest.canonicalize()?;
        for (link, _) in links {
            // Links that chain to each other can escape even when each looks fine alone.
            match dest.join(link).canonicalize() {
                Ok(real) if real.starts_with(&root) => {}
                _ => return Err(unsafe_entry(&link.display().to_string())),
            }
        }
    }
    #[cfg(not(unix))]
    if let Some((link, _)) = links.first() {
        return Err(unsafe_entry(&link.display().to_string()));
    }
    let _ = dest;
    Ok(())
}

pub fn untar_gz(from: impl Read, dest: &Path, strip: usize) -> Result<()> {
    let mut archive = tar::Archive::new(flate2::read::GzDecoder::new(from));
    let mut links = Vec::new();
    std::fs::create_dir_all(dest)?;
    for entry in archive.entries()? {
        let mut entry = entry?;
        let Some(path) = entry_path(&entry.path()?, strip)? else {
            continue;
        };
        let kind = entry.header().entry_type();
        if kind.is_dir() {
            std::fs::create_dir_all(dest.join(&path))?;
        } else if kind.is_file() {
            let mode = entry.header().mode().ok();
            write_file(&dest.join(&path), &mut entry, mode)?;
        } else if kind.is_symlink() {
            let target = entry.link_name()?.map(|t| t.into_owned());
            let target = target.filter(|t| link_stays_inside(&path, t));
            let target = target.ok_or_else(|| unsafe_entry(&path.display().to_string()))?;
            if let Some(parent) = dest.join(&path).parent() {
                std::fs::create_dir_all(parent)?;
            }
            links.push((path, target));
        } else if !kind.is_pax_global_extensions() {
            return Err(unsafe_entry(&path.display().to_string()));
        }
    }
    make_links(dest, &links)
}

/// Unpacks a zip, leaving out entries that start with `skip`.
pub fn unzip(from: impl Read + Seek, dest: &Path, strip: usize, skip: &str) -> Result<()> {
    let mut archive = zip::ZipArchive::new(from)?;
    std::fs::create_dir_all(dest)?;
    for index in 0..archive.len() {
        let mut entry = archive.by_index(index)?;
        let name = entry.name()?.into_owned();
        // On Windows a colon names an alternate data stream of a file.
        if name.contains(['\\', ':']) || entry.is_symlink() {
            return Err(unsafe_entry(&name));
        }
        let Some(path) = entry_path(Path::new(&name), strip)? else {
            continue;
        };
        if !skip.is_empty() && name.starts_with(skip) {
            continue;
        }
        if entry.is_dir() {
            std::fs::create_dir_all(dest.join(path))?;
        } else {
            let mode = entry.unix_mode();
            write_file(&dest.join(path), &mut entry, mode)?;
        }
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::{Cursor, Write};

    enum Entry<'a> {
        File(&'a str, &'a str),
        Link(&'a str, &'a str),
    }

    fn tar_gz(entries: &[Entry]) -> Vec<u8> {
        let gz = flate2::write::GzEncoder::new(Vec::new(), flate2::Compression::fast());
        let mut builder = tar::Builder::new(gz);
        for entry in entries {
            let mut header = tar::Header::new_gnu();
            let (name, data) = match entry {
                Entry::File(name, data) => {
                    header.set_entry_type(tar::EntryType::Regular);
                    (name, data.as_bytes())
                }
                Entry::Link(name, target) => {
                    header.set_entry_type(tar::EntryType::Symlink);
                    header.set_link_name(target).unwrap();
                    (name, &[][..])
                }
            };
            header.set_size(data.len() as u64);
            header.set_mode(0o755);
            // Written by hand: the builder itself refuses "..".
            header.as_gnu_mut().unwrap().name[..name.len()].copy_from_slice(name.as_bytes());
            header.set_cksum();
            builder.append(&header, data).unwrap();
        }
        builder.into_inner().unwrap().finish().unwrap()
    }

    #[cfg(unix)]
    #[test]
    fn a_runtime_keeps_its_links_and_exec_bits() {
        use std::os::unix::fs::PermissionsExt;
        let dir = tempfile::tempdir().unwrap();
        let data = tar_gz(&[
            Entry::File("jre/bin/java", "x"),
            Entry::Link("jre/legal/java", "../bin/java"),
        ]);
        untar_gz(&data[..], dir.path(), 1).unwrap();
        let java = dir.path().join("bin/java");
        assert_ne!(
            std::fs::metadata(&java).unwrap().permissions().mode() & 0o111,
            0
        );
        assert_eq!(
            std::fs::read_to_string(dir.path().join("legal/java")).unwrap(),
            "x"
        );
    }

    #[test]
    fn entries_cannot_leave_the_folder() {
        for bad in [
            vec![Entry::File("jre/../../evil", "x")],
            vec![Entry::File("/etc/evil", "x")],
            vec![Entry::Link("jre/out", "../../evil")],
            vec![Entry::Link("jre/abs", "/etc")],
            vec![Entry::Link("jre/a", "."), Entry::Link("jre/b", "a/..")],
        ] {
            let dir = tempfile::tempdir().unwrap();
            assert!(untar_gz(&tar_gz(&bad)[..], &dir.path().join("out"), 1).is_err());
            assert!(!dir.path().join("evil").exists());
        }
    }

    fn zip_of(name: &str) -> Cursor<Vec<u8>> {
        let mut writer = zip::ZipWriter::new(Cursor::new(Vec::new()));
        writer
            .start_file(name, zip::write::SimpleFileOptions::default())
            .unwrap();
        writer.write_all(b"x").unwrap();
        Cursor::new(writer.finish().unwrap().into_inner())
    }

    #[test]
    fn zip_entries_cannot_leave_the_folder() {
        let dir = tempfile::tempdir().unwrap();
        let out = dir.path().join("out");
        for bad in ["../evil", "a\\..\\evil", "kept.txt:hidden"] {
            assert!(unzip(zip_of(bad), &out, 0, "").is_err(), "{bad}");
        }
        assert!(!dir.path().join("evil").exists());
        unzip(zip_of("bin/kept.txt"), &out, 0, "").unwrap();
        assert_eq!(std::fs::read(out.join("bin/kept.txt")).unwrap(), b"x");
    }
}
