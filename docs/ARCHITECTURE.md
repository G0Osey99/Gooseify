# Gooseify: how it fits together

Gooseify is a Minecraft 1.8.9 client for Hypixel, for macOS (Apple silicon and Intel) and Windows (x64). Two programs:

- **The launcher** (`launcher/`): a Tauri 2 app. Signs in with Microsoft, installs the game, Java and the mods,
  starts the game, and keeps everything up to date.
- **The in-game client** (`mod/`): one mod with every Gooseify feature: menu, HUD editor, PvP mods, Hypixel stats.

```
launcher/src            interface: Svelte 5 + TypeScript
launcher/src/lib/ipc.ts the contract between the interface and the backend. Change it on both sides or not at all
launcher/src-tauri      backend: Rust
mod/core                plain Java, no Minecraft classes: Hypixel stats, tags, parsing, sessions, notes. Unit-tested
mod/src/main            the mod: rendering, menu, HUDs, modules, mixins
mod/src/dev             the script-driven test harness (never shipped)
tools/                  the release tools and `playtest.mjs`, which plays a script in the real installed game
channel/client.json     exactly what the launcher installs: versions, addresses, hashes, licences
assets/                 Inter, Lucide and the app icon
```

## The game

Minecraft 1.8.9 on Fabric Loader with Ornithe (generation 2) and Java 25. Pylon puts LWJGL 3 behind the game's LWJGL 2
calls, so it runs natively on Apple silicon. Argentum, Sarcio and the other speed mods are other people's work: the
launcher downloads them, unmodified, from Modrinth. They are never copied into this repository or our releases.

Game names in our code are Ornithe's *feather* names. Our mod targets Java 25.

## Accounts, and how the game asks for another

Only the launcher signs in and keeps accounts. The switcher on the game's main menu asks it over a connection inside the
computer: when the launcher starts the game it opens a port on 127.0.0.1 and writes that port and a random secret to the
game's standard input. Each question is one line of JSON with the secret, each answer another, and then it's closed.
`link.rs` in the launcher and `LauncherLink` in the mod are the two ends: change both or neither. Anyone without the
secret gets no answer.

So the launcher has to stay open as long as the game. Closing its window while a game runs only hides it: it quits with the
game, or comes back if the game crashed.

Switching in the launcher sets who the next game starts as. The open game keeps its account until it's switched there.

## Rules

- MIT licence. OneLauncher and OneClient are GPL-3.0: never copy their code. Reading them to learn what an API expects is fine.
- Hypixel's rules: nothing that plays for you, shows hidden information, or finds who is behind a nick. Features its
  rules name (freelook, chat macros, and anything that shows who is in range) are left out or switch themselves off
  there. What the rules don't mention stays on.
- No backend of our own, no telemetry. Requests go only to Mojang, Microsoft, Hypixel, Modrinth, Adoptium, Fabric, Ornithe, GitHub,
  and the stats services a player turns on. Discord status, off until a player wants it, talks to the Discord app on
  their computer and to nothing else. A new address goes in `site/data/hosts.json` too, which the website shows.
- Sign-in tokens go in the system's keychain. API keys are encrypted by Windows, and on macOS sit in a file only the
  player's account can read. None of them is ever logged. The game gets the token of the account it plays as and no other.
- Every download is checked against a hash before it's used. That includes the mods and packs a player adds from Modrinth.
- Files are written to a temporary file, then swapped in.
