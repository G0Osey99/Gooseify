<a href="https://gooseify.dev/"><picture><source media="(prefers-reduced-motion: reduce)" srcset="assets/readme/header.webp"><img src="assets/readme/header-moving.webp" width="100%" alt="Gooseify, the 1.8.9 client with nothing to hide. Our goose looks after its bed while the session, alert and game panels follow a game of Bed Wars."></picture></a>

<p align="center">
  <a href="https://github.com/G0Osey99/Gooseify/releases/latest"><img src="https://img.shields.io/github/v/release/G0Osey99/Gooseify?style=flat-square&label=version&labelColor=232325&color=6cb4ff" alt="The latest version"></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/G0Osey99/Gooseify?style=flat-square&label=licence&labelColor=232325&color=6cb4ff" alt="MIT licence"></a>
  <img src="https://img.shields.io/badge/for-Windows%20and%20macOS-6cb4ff?style=flat-square&labelColor=232325" alt="For Windows and macOS">
  <a href="https://discord.gg/GMqtfcDnms"><img src="https://img.shields.io/badge/chat-Discord-6cb4ff?style=flat-square&labelColor=232325" alt="Chat on Discord"></a>
</p>

<p align="center">
  <b><a href="https://gooseify.dev/download/">Download</a></b> &nbsp;·&nbsp;
  <a href="https://gooseify.dev/">Website</a> &nbsp;·&nbsp;
  <a href="https://gooseify.dev/features/">Every mod</a> &nbsp;·&nbsp;
  <a href="https://gooseify.dev/compare/">Beside other clients</a> &nbsp;·&nbsp;
  <a href="https://discord.gg/GMqtfcDnms">Discord</a>
</p>

# Gooseify

A Minecraft 1.8.9 client for Hypixel and PvP, for macOS and Windows. Free and open source, with no ads, no shop and nothing that reports back.

## Know the lobby before the game starts

Hold Tab, and everyone's stars, FKDR and winstreak are beside their name. The stats are part of the client, so nothing gets injected.

<img src="assets/readme/stats.webp" width="100%" alt="The Tab list with eight players, their teams, stars, ratios, winstreaks, ping and tags. One is marked as nicked.">

## Your game, on screen

Generators, resources, team upgrades, who's still in and how tonight is going. Move, resize or switch off any of it.

<img src="assets/readme/huds.webp" width="100%" alt="Five HUDs from a game of Bed Wars: the players by team, upgrades, resources, the session and the game's timers">

## Replays, clips and skins

Record your games, watch them again from anywhere, and save the best part as a video, wide or for phones. Keep your skins in the launcher and change with a click, capes too.

## One menu, one launcher

Right Shift opens over 60 mods, the HUD editor and your profiles. The launcher installs the game, Java and the mods, and keeps them up to date.

<p>
  <img src="assets/readme/menu.webp" width="49.5%" alt="The menu, with a switch for every mod">
  <img src="assets/readme/launcher.webp" width="49.5%" alt="The launcher's home page, ready to play">
</p>

## Fast from the start

Java 25, with Argentum, Cera, Sarcio and other speed mods set up for you, natively on Apple silicon. In a Bed Wars map on a MacBook Pro with an M5 Max, vanilla averages 585 FPS and Gooseify 1,998. Your numbers will differ, and on Windows the gap may be smaller. [How we measured](https://gooseify.dev/compare/#method)

> Not affiliated with or endorsed by Hypixel, Mojang or Microsoft. You need to own Minecraft: Java Edition. The players in the pictures are made up.

## Install

Get the installer from [gooseify.dev](https://gooseify.dev/download/), or from [Releases](https://github.com/G0Osey99/Gooseify/releases):

| Your computer | File |
|---|---|
| Windows 10 or 11 | `windows-x64-setup.exe` |
| Mac with Apple silicon | `macos-arm64.dmg` |
| Mac with Intel, macOS 11 or later | `macos-x64.dmg` |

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
