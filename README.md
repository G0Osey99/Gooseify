# Gooseify

A Minecraft 1.8.9 client for Hypixel and PvP, for macOS and Windows. Free and open source.

See it, compare it and download it at **[g0osey99.github.io/Gooseify](https://g0osey99.github.io/Gooseify/)**. For help, ideas or people to play with, join the **[Discord](https://discord.gg/GMqtfcDnms)**.

- **One launcher.** Sign in with Microsoft and press Play. It installs the game, Java and every mod, and keeps them up to date.
- **Fast.** Runs on Java 25 with Argentum, Cera, Sarcio and other speed mods set up for you, natively on Apple silicon.
- **One menu.** Press Right Shift for every mod, the HUD editor and your profiles.
- **Hypixel stats built in.** Stats for everyone in your lobby, Bed Wars timers, session stats, tags and notes. No injecting.
- **Replays and clips.** Record your games, watch them again from anywhere, and save the best part as a video, wide or for phones.
- **Your skins.** Keep them in the launcher and change with a click, capes too.
- **Made for Bed Wars and duels.** Your resources and team upgrades on screen, blocks at the height limit darkened, and any game two clicks away on the Play page.

> Not affiliated with or endorsed by Hypixel, Mojang or Microsoft. You need to own Minecraft: Java Edition.

## Install

Get the installer from [Releases](https://github.com/G0Osey99/Gooseify/releases): `macos-arm64.dmg` for Apple silicon, `macos-x64.dmg` for Intel Macs, `windows-x64-setup.exe` for Windows.

The app isn't signed yet, so your computer warns the first time. On a Mac, open System Settings, Privacy & Security and press **Open Anyway**. On Windows, press **More info**, then **Run anyway**.

For stats, make a key at [developer.hypixel.net](https://developer.hypixel.net) and paste it under **Stats** in the menu. It stays on your computer and is only sent to Hypixel.

## Is it allowed?

Hypixel has no list of approved clients and says to use mods at your own risk. Gooseify plays nothing for you, shows nothing the game hides and never looks for who is behind a nick. What Hypixel forbids switches itself off there.

## Build it

You need a JDK 25, Node 24 and Rust.

```bash
cd mod && ./gradlew test :core:test remapJar
```

```bash
cd launcher && npm install && npm run tauri dev
```

[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) explains how it fits together, [docs/MOD.md](docs/MOD.md) how to add a mod, and [docs/RELEASING.md](docs/RELEASING.md) how to publish.

## Credits

Gooseify is under the [MIT licence](LICENSE). The speed mods belong to their authors and are downloaded from Modrinth, unchanged: Argentum, Argentum Extras, Cera and Sarcio (QuicksilverMC), Pylon, Async Logger, Exploint, Dynamic FPS, Slipstream, GLA and Windows Priority Boost. Built on [Ornithe](https://ornithemc.net), Fabric Loader, Tauri and Svelte, with the Inter and Lucide fonts.

The Bed Wars height limits come from the [Hypixel Wiki](https://hypixel.fandom.com) and its contributors, collected by [proxhy](https://github.com/proxhyhq/proxhy) (MIT). [That list](mod/core/src/main/resources/dev/gooseify/core/bedwars-heights.txt) is under [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0).

Looking for the old injected overlay? It's now [Gooseify Overlay](https://github.com/G0Osey99/Gooseify-Overlay).
