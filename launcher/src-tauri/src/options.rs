//! Reads the options.txt of a newer Minecraft the way 1.8.9 does. It skips lines it can't read, so without this a
//! player's own keys and language would quietly go back to the defaults.

/// What 1.13 and later call a key after `key.keyboard.`, and its number in 1.8.9.
const KEYS: &[(&str, i32)] = &[
    ("unknown", 0),
    ("escape", 1),
    ("1", 2),
    ("2", 3),
    ("3", 4),
    ("4", 5),
    ("5", 6),
    ("6", 7),
    ("7", 8),
    ("8", 9),
    ("9", 10),
    ("0", 11),
    ("minus", 12),
    ("equal", 13),
    ("backspace", 14),
    ("tab", 15),
    ("q", 16),
    ("w", 17),
    ("e", 18),
    ("r", 19),
    ("t", 20),
    ("y", 21),
    ("u", 22),
    ("i", 23),
    ("o", 24),
    ("p", 25),
    ("left.bracket", 26),
    ("right.bracket", 27),
    ("enter", 28),
    ("left.control", 29),
    ("a", 30),
    ("s", 31),
    ("d", 32),
    ("f", 33),
    ("g", 34),
    ("h", 35),
    ("j", 36),
    ("k", 37),
    ("l", 38),
    ("semicolon", 39),
    ("apostrophe", 40),
    ("grave.accent", 41),
    ("left.shift", 42),
    ("backslash", 43),
    ("z", 44),
    ("x", 45),
    ("c", 46),
    ("v", 47),
    ("b", 48),
    ("n", 49),
    ("m", 50),
    ("comma", 51),
    ("period", 52),
    ("slash", 53),
    ("right.shift", 54),
    ("keypad.multiply", 55),
    ("left.alt", 56),
    ("space", 57),
    ("caps.lock", 58),
    ("f1", 59),
    ("f2", 60),
    ("f3", 61),
    ("f4", 62),
    ("f5", 63),
    ("f6", 64),
    ("f7", 65),
    ("f8", 66),
    ("f9", 67),
    ("f10", 68),
    ("num.lock", 69),
    ("scroll.lock", 70),
    ("keypad.7", 71),
    ("keypad.8", 72),
    ("keypad.9", 73),
    ("keypad.subtract", 74),
    ("keypad.4", 75),
    ("keypad.5", 76),
    ("keypad.6", 77),
    ("keypad.add", 78),
    ("keypad.1", 79),
    ("keypad.2", 80),
    ("keypad.3", 81),
    ("keypad.0", 82),
    ("keypad.decimal", 83),
    ("f11", 87),
    ("f12", 88),
    ("f13", 100),
    ("f14", 101),
    ("f15", 102),
    ("f16", 103),
    ("f17", 104),
    ("f18", 105),
    ("f19", 113),
    ("keypad.equal", 141),
    ("keypad.enter", 156),
    ("right.control", 157),
    ("keypad.divide", 181),
    ("print.screen", 183),
    ("right.alt", 184),
    ("pause", 197),
    ("home", 199),
    ("up", 200),
    ("page.up", 201),
    ("left", 203),
    ("right", 205),
    ("end", 207),
    ("down", 208),
    ("page.down", 209),
    ("insert", 210),
    ("delete", 211),
    ("left.win", 219),
    ("right.win", 220),
    ("menu", 221),
    // 26.3 calls two of them something else.
    ("keypad.period", 83),
    ("application", 221),
];

/// The same options with what 1.8.9 writes differently put its way. A file from 1.8.9 comes out as it went in.
pub fn for_1_8(text: &str) -> String {
    let mut out: String = text
        .lines()
        .filter_map(line)
        .flat_map(|l| [l, "\n".into()])
        .collect();
    if !text.ends_with('\n') {
        out.pop();
    }
    out
}

/// None for a key that 1.8.9 has no number for: without a line it keeps its default.
fn line(line: &str) -> Option<String> {
    let Some((name, value)) = line.split_once(':') else {
        return Some(line.to_owned());
    };
    let value = match name {
        _ if name.starts_with("key_") && value.starts_with("key.") => key(value)?.to_string(),
        "lang" => language(value),
        "resourcePacks" | "incompatibleResourcePacks" => packs(value),
        _ => return Some(line.to_owned()),
    };
    Some(format!("{name}:{value}"))
}

fn key(value: &str) -> Option<i32> {
    // Forge adds what has to be held with it, after another colon.
    let name = value.split(':').next()?;
    if let Some(button) = name.strip_prefix("key.mouse.") {
        let button = match button {
            "left" => 1,
            "right" => 2,
            "middle" => 3,
            n => n.parse().ok().filter(|n| (1..=16).contains(n))?,
        };
        return Some(button - 101);
    }
    let name = name.strip_prefix("key.keyboard.")?;
    KEYS.iter().find(|(k, _)| *k == name).map(|(_, code)| *code)
}

/// `de_de` was `de_DE` up to 1.10.
fn language(value: &str) -> String {
    match value.split_once('_') {
        Some((language, country)) => format!("{language}_{}", country.to_uppercase()),
        None => value.to_owned(),
    }
}

/// Newer versions list their own packs too, and write `file/` before the player's.
fn packs(value: &str) -> String {
    let Ok(names) = serde_json::from_str::<Vec<String>>(value) else {
        return value.to_owned();
    };
    if !names
        .iter()
        .any(|n| n == "vanilla" || n.starts_with("file/"))
    {
        return value.to_owned();
    }
    let own: Vec<_> = names
        .iter()
        .filter_map(|n| n.strip_prefix("file/"))
        .collect();
    serde_json::to_string(&own).unwrap_or_else(|_| "[]".into())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_newer_versions_options_are_read() {
        let newer = "version:4325\nfov:0.5\nlang:de_de\nresourcePacks:[\"vanilla\",\"fabric\",\"file/Fast \\\"PvP\\\".zip\"]\nincompatibleResourcePacks:[\"file/Fast \\\"PvP\\\".zip\"]\nkey_key.attack:key.mouse.left\nkey_key.use:key.mouse.right\nkey_key.pickItem:key.mouse.4\nkey_key.forward:key.keyboard.w\nkey_key.sprint:key.keyboard.left.control\nkey_key.sneak:key.keyboard.left.shift:NONE\nkey_key.drop:key.keyboard.unknown\nkey_key.chat:key.keyboard.world.1\nkey_key.command:key.keyboard.keypad.period\nsoundCategory_master:0.25\n";
        let ours = "version:4325\nfov:0.5\nlang:de_DE\nresourcePacks:[\"Fast \\\"PvP\\\".zip\"]\nincompatibleResourcePacks:[\"Fast \\\"PvP\\\".zip\"]\nkey_key.attack:-100\nkey_key.use:-99\nkey_key.pickItem:-97\nkey_key.forward:17\nkey_key.sprint:29\nkey_key.sneak:42\nkey_key.drop:0\nkey_key.command:83\nsoundCategory_master:0.25\n";
        assert_eq!(for_1_8(newer), ours);
        assert_eq!(for_1_8(ours), ours);
    }

    #[test]
    fn options_from_1_8_stay_as_they_are() {
        for text in [
            "",
            "new",
            "invertYMouse:false\nlang:en_US\nresourcePacks:[\"a.zip\"]\nkey_key.attack:-100\nkey_key.forward:17",
            "lastServer:mc.hypixel.net:25565\nresourcePacks:[]\nresourcePacks:not a list\n",
        ] {
            assert_eq!(for_1_8(text), text);
        }
    }

    #[test]
    fn every_key_has_one_number() {
        let mut names: Vec<_> = KEYS.iter().map(|k| k.0).collect();
        names.sort_unstable();
        names.dedup();
        assert_eq!(names.len(), KEYS.len());
    }
}
