# Releasing

Push a tag and `.github/workflows/build.yml` builds, tests and publishes it:

1. Write the notes in `docs/releases/v0.1.0-beta.1.md`.
2. Tag it: `git tag v0.1.0-beta.1 && git push origin v0.1.0-beta.1`. A version with a `-` is a pre-release.

Check that the last build of `main` passed on Apple silicon first. GitHub is often short of those machines, so a release
builds that installer on an Intel Mac and doesn't wait for the test on the real thing.

The tag's version is written into the mod and the launcher during the build, so nothing has to be bumped by hand.
To change it in the repository too: `node tools/version.mjs 0.1.0-beta.1`.

## What a release contains

| File | For |
|---|---|
| `Gooseify-<version>-macos-arm64.dmg`, `-macos-x64.dmg`, `-windows-x64-setup.exe` | Players |
| `gooseify-<version>.jar` | The launcher, which downloads our mod from here |
| `client.json` | The launcher: every file it installs, pinned by hash |
| `latest.json`, `client.json.sig`, `*.app.tar.gz`, `*.sig` | Automatic updates. Only with a signing key |

`assets/icon/make_icons.py` draws the pictures in the installers. After the build, look for a warning that it was "Built
again without Finder": that Mac installer works, but its window is plain. Running the job again usually brings it back.

## Updates

A launcher built with the update key looks for a newer one each time it opens, and again after each game. With Automatic
updates on, it checks the signature, installs the update and opens again. It tries a version once, never while the game
runs. Beta 6 and older were built without a key, so their players install the next one by hand.

`node tools/updatetest.mjs` watches that happen on the computer it runs on, with a throwaway key and a launcher under
another name. It takes a few minutes. The Updates workflow runs it on Windows and a Mac when a pull request changes the launcher.

## The website

`site/` is the website, plain files with nothing to install. `.github/workflows/site.yml` puts it on GitHub Pages when
`main` changes and again after each release, so the downloads and "New in" list are always the newest ones. The list
comes from the bold start of each point in `docs/releases/`. It needs Settings, Pages, Source set to "GitHub Actions" once.

To see it here: `node site/build.mjs`, then `python3 -m http.server --directory site/dist`. The speeds on it come from
`tools/bench/`; after a new run, `node site/bench.mjs results.txt` averages what it printed into the site.

## Discord

`tools/discord.mjs` holds the channels, rules and filters of our Discord server and makes the real one match, through our
bot. Its first lines say how. `tools/changelog.mjs` posts in #changelogs: the Changelog workflow runs it when `main` changes,
and the Build workflow after a release. Each commit's title is a line there, so write it for players.

## Values the owner sets

In the repository's Settings, under Secrets and variables, Actions.

| Name | Kind | What it is | Without it |
|---|---|---|---|
| `GOOSEIFY_MSA_CLIENT_ID` | Variable | The Microsoft app's client ID | Nobody can sign in |
| `GOOSEIFY_UPDATE_PUBLIC_KEY` | Variable | The contents of the `.pub` file below | No automatic updates |
| `TAURI_SIGNING_PRIVATE_KEY` | Secret | The contents of the private key file | No automatic updates |
| `TAURI_SIGNING_PRIVATE_KEY_PASSWORD` | Secret | Its password | No automatic updates |
| `DISCORD_CHANGELOG_WEBHOOK` | Secret | Where changes are posted on Discord | Nothing is posted |

Make the key once, on your own computer, and keep a copy somewhere safe. If it's lost, installed launchers can
never update themselves again:

```bash
cd launcher && npx tauri signer generate -w ~/.gooseify/update.key
```

With the [GitHub CLI](https://cli.github.com), the rest is:

```bash
gh secret set TAURI_SIGNING_PRIVATE_KEY --repo G0Osey99/Gooseify < ~/.gooseify/update.key
```

```bash
gh secret set TAURI_SIGNING_PRIVATE_KEY_PASSWORD --repo G0Osey99/Gooseify
```

```bash
gh variable set GOOSEIFY_UPDATE_PUBLIC_KEY --repo G0Osey99/Gooseify < ~/.gooseify/update.key.pub
```

For the messages on Discord, with the bot's token in this Mac's keychain:

```bash
node tools/discord.mjs hook | gh secret set DISCORD_CHANGELOG_WEBHOOK --repo G0Osey99/Gooseify
```

Discord status needs an application at [discord.com/developers](https://discord.com/developers/applications), named
Gooseify and with our icon. Its Application ID isn't a secret and goes in `mod/gradle.properties` as `discord_app_id`.
While that's empty, the mod isn't in the menu or on the website.

The Microsoft app needs the platform "Mobile and desktop applications" with the redirect `http://localhost`, and
Microsoft's approval to use the Minecraft services.

## Not signed for Apple or Microsoft

Without a paid Apple developer account and a Windows certificate, macOS and Windows warn the first time the launcher
is opened. On a Mac: System Settings, Privacy & Security, Open Anyway. On Windows: More info, Run anyway.

## Changing what gets installed

`channel/client.json` pins Minecraft's loader, Java and every speed mod by hash. `tools/channel.mjs` lists the
mods and writes the file. It stops when a mod's licence has changed since it was reviewed.
