//! The skins a player keeps. Each picture is a file named after its own pixels, so the name a player gives it is only
//! ever text in the list beside them and never part of a path.

use std::io::Read;
use std::path::{Path, PathBuf};
use std::sync::{Mutex, PoisonError};

use base64::prelude::{Engine, BASE64_STANDARD};
use serde::{Deserialize, Serialize};

use super::image::{self, Flaw, Model, Picture, MOST_BYTES};
use crate::error::{AppError, Result};
use crate::fsx;

const LONGEST_NAME: usize = 40;
const UNNAMED: &str = "Skin";

#[derive(Debug, Clone, Serialize, Deserialize)]
struct Entry {
    id: String,
    name: String,
    model: Model,
    /// What Mojang calls the picture, once it has been worn.
    #[serde(default)]
    texture: Option<String>,
}

/// A skin as the interface sees it.
#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct Saved {
    pub id: String,
    pub name: String,
    pub model: Model,
    /// The picture as a data address.
    pub image: String,
}

pub struct Library {
    folder: PathBuf,
    /// Held while the list is read and written again.
    changing: Mutex<()>,
}

pub fn data_address(png: &[u8]) -> String {
    format!("data:image/png;base64,{}", BASE64_STANDARD.encode(png))
}

/// Only what `fingerprint` makes, so an id from the interface can't name any other file.
fn is_id(text: &str) -> bool {
    text.len() == 32
        && text
            .bytes()
            .all(|b| b.is_ascii_digit() || (b'a'..=b'f').contains(&b))
}

/// A name on one line, without the characters that turn the text around it.
fn tidy(name: &str) -> Option<String> {
    let turns = |c: &char| matches!(c, '\u{202a}'..='\u{202e}' | '\u{2066}'..='\u{2069}');
    let name: String = name
        .chars()
        .filter(|c| !turns(c))
        .map(|c| if c.is_control() { ' ' } else { c })
        .collect();
    let name = name.split_whitespace().collect::<Vec<_>>().join(" ");
    let name: String = name.chars().take(LONGEST_NAME).collect();
    let name = name.trim_end();
    (!name.is_empty()).then(|| name.to_owned())
}

/// `name`, or with the first number that makes it the only one.
fn unlike(name: String, entries: &[Entry]) -> String {
    let taken = |name: &str| entries.iter().any(|e| e.name == name);
    if !taken(&name) {
        return name;
    }
    let numbered = (2..).map(|n| format!("{name} {n}"));
    numbered.into_iter().find(|n| !taken(n)).unwrap_or(name)
}

fn missing() -> AppError {
    AppError::unknown("That skin isn't there", "Reopen this page")
}

fn unfit(file: &str, flaw: Flaw) -> AppError {
    let reason = match flaw {
        Flaw::NotPng => "A skin is a PNG file".to_owned(),
        Flaw::Damaged => {
            "The file is damaged. Download it again, or save it again in a picture editor"
                .to_owned()
        }
        Flaw::Size(width, height) => {
            format!(
                "It's {width} by {height} pixels. A skin is 64 by 64, or 64 by 32 for an old one"
            )
        }
    };
    AppError::unknown(format!("{file} can't be added"), reason)
}

fn open(path: &Path) -> std::io::Result<Vec<u8>> {
    let mut data = Vec::new();
    let file = std::fs::File::open(path)?;
    // Cut off, a larger file is a damaged one.
    file.take(MOST_BYTES).read_to_end(&mut data)?;
    Ok(data)
}

impl Library {
    pub fn new(folder: PathBuf) -> Self {
        Self {
            folder,
            changing: Mutex::default(),
        }
    }

    fn index(&self) -> PathBuf {
        self.folder.join("skins.json")
    }

    fn file(&self, id: &str) -> PathBuf {
        self.folder.join(format!("{id}.png"))
    }

    /// The list, without what's gone from the folder and with what's new there: a skin taken back out of the bin, or
    /// every one of them if the list itself was lost.
    fn entries(&self) -> Vec<Entry> {
        let listed: Vec<Entry> = fsx::read_json_or_default(&self.index());
        let mut entries: Vec<Entry> = Vec::new();
        for entry in listed {
            let known = entries.iter().any(|e| e.id == entry.id);
            if is_id(&entry.id) && !known && self.file(&entry.id).is_file() {
                entries.push(entry);
            }
        }
        let files = std::fs::read_dir(&self.folder).into_iter().flatten();
        let mut found: Vec<String> = files
            .filter_map(|file| file.ok()?.file_name().into_string().ok())
            .filter_map(|name| name.strip_suffix(".png").map(str::to_owned))
            .filter(|id| is_id(id) && !entries.iter().any(|e| e.id == *id))
            .collect();
        found.sort();
        for id in found {
            if let Some((_, picture)) = self.read(&id) {
                entries.push(Entry {
                    id,
                    name: unlike(UNNAMED.into(), &entries),
                    model: picture.model(),
                    texture: None,
                });
            }
        }
        entries
    }

    fn read(&self, id: &str) -> Option<(Vec<u8>, Picture)> {
        let data = open(&self.file(id)).ok()?;
        let picture = image::skin(&data).ok()?;
        Some((data, picture))
    }

    /// Whether the picture is there and still the one it was. A disk or another program can damage it.
    fn is_whole(&self, id: &str) -> bool {
        self.read(id).is_some_and(|(_, p)| p.fingerprint() == id)
    }

    /// Reads the list, changes it and writes it again. Nothing is written when `edit` fails.
    fn change<T>(&self, edit: impl FnOnce(&mut Vec<Entry>) -> Result<T>) -> Result<T> {
        let _one = self.changing.lock().unwrap_or_else(PoisonError::into_inner);
        let mut entries = self.entries();
        let done = edit(&mut entries)?;
        fsx::write_json(&self.index(), &entries)?;
        Ok(done)
    }

    /// The newest first.
    pub fn list(&self) -> Vec<Saved> {
        let saved = |entry: Entry| {
            let (data, _) = self.read(&entry.id)?;
            Some(Saved {
                image: data_address(&data),
                id: entry.id,
                name: entry.name,
                model: entry.model,
            })
        };
        self.entries().into_iter().filter_map(saved).collect()
    }

    /// One skin to wear: its file, its name and its model.
    pub fn get(&self, id: &str) -> Result<(Vec<u8>, String, Model)> {
        let entry = self.entries().into_iter().find(|e| e.id == id);
        let entry = entry.ok_or_else(missing)?;
        let (data, _) = self.read(id).ok_or_else(missing)?;
        Ok((data, entry.name, entry.model))
    }

    fn put(&self, entries: &mut Vec<Entry>, name: &str, new: (Picture, Model)) -> Result<String> {
        let (picture, model) = new;
        let id = picture.fingerprint();
        let known = entries.iter().any(|e| e.id == id);
        if known && self.is_whole(&id) {
            return Ok(id);
        }
        let data = picture
            .to_png()
            .map_err(|_| AppError::unknown("The skin couldn't be saved", "Try again"))?;
        fsx::atomic_write(&self.file(&id), &data)?;
        if known {
            return Ok(id);
        }
        let name = tidy(name).unwrap_or_else(|| UNNAMED.into());
        let entry = Entry {
            id: id.clone(),
            name: unlike(name, entries),
            model,
            texture: None,
        };
        entries.insert(0, entry);
        Ok(id)
    }

    /// Every file is checked before any is kept. Gives their ids, also of the ones that were there already.
    pub fn add(&self, sources: &[PathBuf]) -> Result<Vec<String>> {
        let mut pictures = Vec::new();
        for source in sources {
            let file = source.file_name().and_then(|n| n.to_str());
            let file = fsx::plain_name(file.unwrap_or_default());
            let picture = image::skin(&open(source)?).map_err(|flaw| unfit(&file, flaw))?;
            let stem = Path::new(&file).file_stem().and_then(|s| s.to_str());
            pictures.push((stem.unwrap_or_default().to_owned(), picture));
        }
        self.change(|entries| {
            let add = |(name, picture): (String, Picture)| {
                let model = picture.model();
                self.put(entries, &name, (picture, model))
            };
            pictures.into_iter().map(add).collect()
        })
    }

    /// Keeps a skin that came from Mojang. Gives the name it got, or nothing if it was here already.
    pub fn keep(
        &self,
        name: &str,
        picture: Picture,
        model: Model,
        texture: &str,
    ) -> Result<Option<String>> {
        self.change(|entries| {
            let id = picture.fingerprint();
            let new = !(entries.iter().any(|e| e.id == id) && self.is_whole(&id));
            self.put(entries, name, (picture, model))?;
            let entry = entries.iter_mut().find(|e| e.id == id);
            let entry = entry.ok_or_else(missing)?;
            entry.texture = Some(texture.to_owned());
            Ok(new.then(|| entry.name.clone()))
        })
    }

    /// The skin that Mojang has under this name, or that has these pixels. Not one whose picture is damaged: it would
    /// look saved, and be lost once another takes its place.
    pub fn find(&self, texture: &str, picture: Option<&Picture>) -> Option<String> {
        let mut entries = self.entries();
        entries.retain(|e| self.is_whole(&e.id));
        let worn = entries
            .iter()
            .find(|e| e.texture.as_deref() == Some(texture));
        let same = || {
            let id = picture?.fingerprint();
            entries.iter().find(|e| e.id == id)
        };
        worn.or_else(same).map(|e| e.id.clone())
    }

    /// Remembers what Mojang calls a skin that was just put on.
    pub fn worn(&self, id: &str, texture: &str) -> Result<()> {
        self.edit(id, |entry| entry.texture = Some(texture.to_owned()))
    }

    pub fn rename(&self, id: &str, name: &str) -> Result<()> {
        let name = tidy(name).ok_or_else(|| {
            AppError::unknown("A skin needs a name", "Type one, then save it again")
        })?;
        self.edit(id, |entry| entry.name = name)
    }

    pub fn set_model(&self, id: &str, model: Model) -> Result<()> {
        self.edit(id, |entry| entry.model = model)
    }

    fn edit(&self, id: &str, edit: impl FnOnce(&mut Entry)) -> Result<()> {
        self.change(|entries| {
            edit(
                entries
                    .iter_mut()
                    .find(|e| e.id == id)
                    .ok_or_else(missing)?,
            );
            Ok(())
        })
    }

    /// Hands the file to `bin`, and takes the skin off the list once that worked.
    pub fn remove(&self, id: &str, bin: impl FnOnce(&Path) -> Result<()>) -> Result<()> {
        self.change(|entries| {
            let at = entries.iter().position(|e| e.id == id);
            let at = at.ok_or_else(missing)?;
            bin(&self.file(id))?;
            entries.remove(at);
            Ok(())
        })
    }
}

#[cfg(test)]
mod tests {
    use super::super::image::tests::{painted, SOLID};
    use super::*;

    struct Home {
        dir: tempfile::TempDir,
        library: Library,
    }

    fn home() -> Home {
        let dir = tempfile::tempdir().unwrap();
        let library = Library::new(dir.path().join("data").join("skins"));
        Home { dir, library }
    }

    impl Home {
        /// A picture of its own colour on the player's computer.
        fn file(&self, name: &str, shade: u8) -> PathBuf {
            let path = self.dir.path().join(name);
            std::fs::write(&path, painted(64, 64, [shade, 0, 0, 255], &[])).unwrap();
            path
        }

        fn names(&self) -> Vec<String> {
            self.library.list().into_iter().map(|s| s.name).collect()
        }
    }

    #[test]
    fn skins_are_added_renamed_changed_and_deleted() {
        let home = home();
        assert!(home.library.list().is_empty());
        let knight = home.library.add(&[home.file("Knight.png", 1)]).unwrap();
        let duck = home.library.add(&[home.file("Duck.PNG", 2)]).unwrap();
        assert_eq!(home.names(), ["Duck", "Knight"], "the newest first");
        assert_eq!(home.library.list()[0].model, Model::Classic);

        home.library.rename(&duck[0], "  Pond \n duck ").unwrap();
        home.library.set_model(&duck[0], Model::Slim).unwrap();
        // As if the launcher was started again.
        let library = Library::new(home.library.folder.clone());
        let saved = &library.list()[0];
        assert_eq!(
            (saved.name.as_str(), saved.model),
            ("Pond duck", Model::Slim)
        );
        assert!(saved.image.starts_with("data:image/png;base64,iVBOR"));

        let refused = |_: &Path| Err(AppError::unknown("The bin is full", ""));
        assert!(library.remove(&knight[0], refused).is_err());
        assert_eq!(library.list().len(), 2);
        let file = library.file(&knight[0]);
        library
            .remove(&knight[0], |path| {
                assert_eq!(path, file);
                Ok(std::fs::remove_file(path)?)
            })
            .unwrap();
        assert_eq!(home.names(), ["Pond duck"]);
    }

    #[test]
    fn the_same_skin_is_kept_once_and_the_same_name_gets_a_number() {
        let home = home();
        let first = home.library.add(&[home.file("skin.png", 1)]).unwrap();
        home.library.rename(&first[0], "Mine").unwrap();
        let again = home.library.add(&[home.file("copy.png", 1)]).unwrap();
        assert_eq!(first, again);
        assert_eq!(home.names(), ["Mine"]);
        std::fs::create_dir(home.dir.path().join("other")).unwrap();
        let files = [home.file("Mine.png", 2), home.file("other/Mine.png", 3)];
        home.library.add(&files).unwrap();
        assert_eq!(home.names(), ["Mine 3", "Mine 2", "Mine"]);
    }

    #[test]
    fn one_bad_file_keeps_all_of_them_out_and_says_why() {
        let home = home();
        let good = home.file("good.png", 1);
        let with = |name: &str, data: &[u8]| {
            let path = home.dir.path().join(name);
            std::fs::write(&path, data).unwrap();
            home.library.add(&[good.clone(), path]).unwrap_err()
        };
        let large = with("large.png", &painted(128, 128, SOLID, &[]));
        assert_eq!(large.title, "large.png can't be added");
        assert_eq!(
            large.detail,
            "It's 128 by 128 pixels. A skin is 64 by 64, or 64 by 32 for an old one"
        );
        let photo = with("photo.png", b"\xff\xd8\xff\xe0 a photo named png");
        assert_eq!(photo.detail, "A skin is a PNG file");
        let whole = painted(64, 64, SOLID, &[]);
        let half = with("half.png", &whole[..whole.len() / 2]);
        assert!(half.detail.starts_with("The file is damaged"));
        let mut long = whole;
        long.resize(MOST_BYTES as usize * 2, 0);
        // What comes after a PNG is ignored, as everywhere else.
        std::fs::write(home.dir.path().join("long.png"), long).unwrap();
        assert!(home
            .library
            .add(&[home.dir.path().join("long.png")])
            .is_ok());
        assert_eq!(home.names(), ["long"]);
        assert!(home
            .library
            .add(&[home.dir.path().join("gone.png")])
            .is_err());
        assert!(home.library.add(&[home.dir.path().into()]).is_err());
    }

    #[test]
    fn odd_names_stay_text_and_never_become_a_path() {
        let home = home();
        let id = home
            .library
            .add(&[home.file("a.png", 1)])
            .unwrap()
            .remove(0);
        let before = std::fs::read_dir(&home.library.folder).unwrap().count();
        for (typed, kept) in [
            ("../../settings", "../../settings"),
            ("C:\\Windows\\CON", "C:\\Windows\\CON"),
            (
                "<img src=x onerror=alert(1)>",
                "<img src=x onerror=alert(1)>",
            ),
            ("\u{202e}gnp.exe\u{2069}\0", "gnp.exe"),
            ("ガチョウ 🪿", "ガチョウ 🪿"),
            ("\"quoted\"\t{json}", "\"quoted\" {json}"),
        ] {
            home.library.rename(&id, typed).unwrap();
            assert_eq!(home.names(), [kept]);
        }
        home.library.rename(&id, &"é".repeat(500)).unwrap();
        assert_eq!(home.names()[0].chars().count(), LONGEST_NAME);
        for empty in ["", "  \n", "\u{202e}"] {
            let error = home.library.rename(&id, empty).unwrap_err();
            assert_eq!(error.title, "A skin needs a name");
        }
        assert_eq!(
            std::fs::read_dir(&home.library.folder).unwrap().count(),
            before
        );
        let nameless = home.library.add(&[home.file("\u{2066}.png", 7)]).unwrap();
        assert_eq!(home.library.get(&nameless[0]).unwrap().1, UNNAMED);
    }

    #[test]
    fn an_id_can_only_be_one_of_the_skins() {
        let home = home();
        let id = home
            .library
            .add(&[home.file("a.png", 1)])
            .unwrap()
            .remove(0);
        let outside = home.dir.path().join("data").join("settings.png");
        std::fs::write(&outside, painted(64, 64, SOLID, &[])).unwrap();
        for bad in [
            "../settings",
            "..\\settings",
            "/etc/passwd",
            "skins",
            "",
            &id.to_uppercase(),
            &format!("../skins/{id}"),
            &format!("{id}\0"),
            &"0".repeat(32),
        ] {
            assert!(home.library.get(bad).is_err(), "{bad}");
            assert!(home.library.rename(bad, "x").is_err(), "{bad}");
            assert!(home.library.set_model(bad, Model::Slim).is_err(), "{bad}");
            let bin = |_: &Path| panic!("{bad} reached the bin");
            assert!(home.library.remove(bad, bin).is_err(), "{bad}");
        }
        // Someone else's list can't reach out either.
        let listed = [&id, "../settings", &id]
            .map(|id| serde_json::json!({"id": id, "name": "x", "model": "slim"}));
        fsx::write_json(&home.library.index(), &listed).unwrap();
        assert_eq!(home.names(), ["x"]);
    }

    #[test]
    fn a_damaged_picture_is_not_a_saved_one_and_can_be_added_again() {
        let home = home();
        let mine = home.file("Mine.png", 1);
        let id = home
            .library
            .add(std::slice::from_ref(&mine))
            .unwrap()
            .remove(0);
        home.library.rename(&id, "Pond").unwrap();
        home.library.worn(&id, "01d5").unwrap();
        assert_eq!(home.library.find("01d5", None), Some(id.clone()));
        let other = std::fs::read(home.file("other.png", 2)).unwrap();
        for damage in [&b""[..], &other] {
            std::fs::write(home.library.file(&id), damage).unwrap();
            assert_eq!(home.library.find("01d5", None), None);
            let picture = image::skin(&open(&mine).unwrap()).unwrap();
            let kept = home.library.keep("x", picture, Model::Classic, "01d5");
            assert_eq!(kept.unwrap().as_deref(), Some("Pond"));
            assert_eq!(home.library.find("01d5", None), Some(id.clone()));
        }
        std::fs::write(home.library.file(&id), "").unwrap();
        assert!(home.library.list().is_empty());
        assert_eq!(home.library.add(&[mine]).unwrap(), [id]);
        assert_eq!(home.names(), ["Pond"]);
    }

    #[test]
    fn a_lost_list_or_file_loses_nothing_else() {
        let home = home();
        let files = [home.file("a.png", 1), home.file("b.png", 2)];
        let ids = home.library.add(&files).unwrap();
        std::fs::write(home.library.index(), "{ half").unwrap();
        assert_eq!(home.library.list().len(), 2);
        assert!(home.names().contains(&"Skin 2".to_owned()));

        std::fs::write(home.library.file(&ids[0]), "not a picture any more").unwrap();
        std::fs::write(home.library.folder.join("notes.txt"), "mine").unwrap();
        std::fs::write(home.library.folder.join("mine.png"), "mine").unwrap();
        assert_eq!(home.library.list().len(), 1);
        std::fs::remove_file(home.library.file(&ids[1])).unwrap();
        assert!(home.library.list().is_empty());
        assert!(home.library.get(&ids[1]).is_err());
    }
}
