//! Mojang's version file and asset index.

use std::collections::BTreeMap;

use serde::Deserialize;

use crate::platform::Platform;

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Version {
    pub minecraft_arguments: String,
    pub asset_index: Indexed,
    pub downloads: Downloads,
    pub libraries: Vec<Library>,
}

#[derive(Debug, Deserialize)]
pub struct Indexed {
    pub id: String,
    pub url: String,
    pub sha1: String,
    pub size: u64,
}

#[derive(Debug, Deserialize)]
pub struct Downloads {
    pub client: Artifact,
}

#[derive(Debug, Deserialize, Clone)]
pub struct Artifact {
    #[serde(default)]
    pub path: String,
    pub url: String,
    pub sha1: String,
    pub size: u64,
}

#[derive(Debug, Deserialize)]
pub struct Library {
    pub name: String,
    #[serde(default)]
    pub downloads: LibraryDownloads,
    #[serde(default)]
    pub natives: BTreeMap<String, String>,
    #[serde(default)]
    pub rules: Vec<Rule>,
}

#[derive(Debug, Default, Deserialize)]
pub struct LibraryDownloads {
    pub artifact: Option<Artifact>,
    #[serde(default)]
    pub classifiers: BTreeMap<String, Artifact>,
}

#[derive(Debug, Deserialize)]
pub struct Rule {
    pub action: String,
    pub os: Option<RuleOs>,
}

#[derive(Debug, Deserialize)]
pub struct RuleOs {
    pub name: Option<String>,
    pub arch: Option<String>,
    pub version: Option<String>,
}

/// The last rule that applies wins. No rules means yes; rules that never apply mean no.
pub fn allowed(rules: &[Rule], platform: Platform) -> bool {
    let applies = |rule: &Rule| match &rule.os {
        None => true,
        // Version and 32-bit conditions never describe a computer Gooseify runs on.
        Some(os) => {
            os.name.as_deref().is_none_or(|n| n == platform.mojang_os())
                && os.version.is_none()
                && os.arch.as_deref() != Some("x86")
        }
    };
    rules.is_empty()
        || rules
            .iter()
            .rfind(|r| applies(r))
            .is_some_and(|r| r.action == "allow")
}

/// `group:artifact`, the part that makes two entries the same library.
pub fn module(name: &str) -> &str {
    name.match_indices(':')
        .nth(1)
        .map_or(name, |(at, _)| &name[..at])
}

#[derive(Debug, Default)]
pub struct Selected {
    pub classpath: Vec<Artifact>,
    pub natives: Vec<Artifact>,
}

/// Libraries for this platform, without `excluded` and without those `replaced` by the loader's.
pub fn select(
    version: &Version,
    platform: Platform,
    excluded: &[String],
    replaced: &[&str],
) -> Selected {
    let mut selected = Selected::default();
    for library in &version.libraries {
        let skip = !allowed(&library.rules, platform)
            || excluded
                .iter()
                .any(|p| library.name.starts_with(p.as_str()))
            || replaced.contains(&module(&library.name));
        if skip {
            continue;
        }
        if let Some(classifier) = library.natives.get(platform.mojang_os()) {
            let classifier = classifier.replace("${arch}", "64");
            selected
                .natives
                .extend(library.downloads.classifiers.get(&classifier).cloned());
        } else {
            selected
                .classpath
                .extend(library.downloads.artifact.clone());
        }
    }
    selected
}

#[derive(Debug, Deserialize)]
pub struct AssetIndex {
    pub objects: BTreeMap<String, AssetObject>,
}

#[derive(Debug, Deserialize)]
pub struct AssetObject {
    pub hash: String,
    pub size: u64,
}

impl AssetObject {
    /// `ab/abcdef…`, or nothing when the hash isn't one.
    pub fn relative(&self) -> Option<String> {
        let valid = self.hash.len() == 40 && self.hash.bytes().all(|b| b.is_ascii_hexdigit());
        valid.then(|| format!("{}/{}", &self.hash[..2], self.hash))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn rules(value: serde_json::Value) -> Vec<Rule> {
        serde_json::from_value(value).unwrap()
    }

    #[test]
    fn rules_follow_the_last_match() {
        let not_mac = rules(json!([{"action":"allow"},{"action":"disallow","os":{"name":"osx"}}]));
        assert!(!allowed(&not_mac, Platform::MacArm64));
        assert!(allowed(&not_mac, Platform::WindowsX64));
        let only_mac = rules(json!([{"action":"allow","os":{"name":"osx"}}]));
        assert!(allowed(&only_mac, Platform::MacX64));
        assert!(!allowed(&only_mac, Platform::WindowsX64));
        assert!(allowed(&[], Platform::WindowsX64));
    }

    #[test]
    fn lwjgl2_is_left_out_and_natives_are_separated() {
        let artifact = |p: &str| json!({"path": p, "url": "https://x/a", "sha1": "a", "size": 1});
        let version: Version = serde_json::from_value(json!({
            "minecraftArguments": "",
            "assetIndex": {"id":"1.8","url":"u","sha1":"a","size":1},
            "downloads": {"client": artifact("c")},
            "libraries": [
                {"name":"org.lwjgl.lwjgl:lwjgl:2.9.4","downloads":{"artifact":artifact("l")}},
                {"name":"com.google.guava:guava:17.0","downloads":{"artifact":artifact("g")}},
                {"name":"a:replaced:1","downloads":{"artifact":artifact("r")}},
                {"name":"tv.twitch:p:6","natives":{"windows":"natives-windows-${arch}"},
                 "downloads":{"classifiers":{"natives-windows-64":artifact("n")}}}
            ]
        }))
        .unwrap();
        let excluded = vec!["org.lwjgl.lwjgl:".to_owned()];
        let picked = select(&version, Platform::WindowsX64, &excluded, &["a:replaced"]);
        assert_eq!(picked.classpath.len(), 1);
        assert_eq!(picked.classpath[0].path, "g");
        assert_eq!(picked.natives[0].path, "n");
    }

    #[test]
    fn asset_hashes_must_be_hashes() {
        let good = AssetObject {
            hash: "ab".repeat(20),
            size: 1,
        };
        assert!(good.relative().unwrap().starts_with("ab/"));
        assert!(AssetObject {
            hash: "../x".into(),
            size: 1
        }
        .relative()
        .is_none());
    }
}
