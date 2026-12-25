# Releasing

New work goes on the `beta` branch, and betas are tagged there. `main` is what the last full release is made of. When a
beta is ready for everyone, merge `beta` into `main` and tag the full version. A fix that 1.0 can't wait for goes on
`main`, and from there into `beta`. Tag a new beta after such a release, as the Beta channel gets whatever came last.

1. Write the notes in `docs/releases/v0.1.0-beta.1.md`.
2. Tag it: `git tag v0.1.0-beta.1 && git push origin v0.1.0-beta.1`. The Build workflow builds and tests it, and makes a
   release called "(being tested)". Launchers and the website don't look at it yet.
3. Download the installer from that release, install it over your own and play a game.
4. On GitHub: Actions, Go live, Run workflow on `main`, with the version `0.1.0-beta.1`. Now everyone on the Beta channel
   gets it and Discord hears about it. A version without a `-` also becomes the latest stable release: everyone gets
   that one, and the website offers it.
   GitHub can list a new version below older ones from the same day. Its list then goes on those too, as launchers read
   the first one.

Something wrong in step 3? Leave that release where it is, fix it and tag the next version.

Check that the last build of `main` passed on Apple silicon first. GitHub is often short of those machines, so a release
builds that installer on an Intel Mac and doesn't wait for the test on the real thing.

After changing what the launcher is built from, run `node tools/licences.mjs`. It writes the licences that come with the
app, and the build stops when they're out of date.

The tag's version is written into the mod and the launcher during the build, so nothing has to be bumped by hand.
To change it in the repository too: `node tools/version.mjs 0.1.0-beta.1`.

## Going back

If a version turns out bad, run Go live again with the number of the last good one. Players get that version's mods the
next time they press Play, and nobody else gets the bad launcher. It works because the good version's list is signed
again with today's date, and launchers take whichever list is newest. Running it with the bad version's number undoes it.

- Going back to a beta changes nothing for the Stable channel. Going back to a full version takes the Beta channel along,
  so run Go live again with the newest beta if that one is fine.
- **Never delete a release, or a file in one.** Each version's list points at files in its own release, so deleting one
  stops Play for everyone who hasn't finished downloading it. Leave "immutable releases" off in the repository's
  settings too, or the list can't be replaced.
- A launcher that has already updated itself stays as it is, because launchers never go back. If the launcher is what's
  broken, go back first to stop it spreading, then release a new version with the fix.
- Someone who has switched automatic updates off keeps the version they have.

`node --test tools/test/golive.test.mjs` tries all of this on a stand-in for GitHub, with a throwaway key.

## What a release contains

| File | For |
|---|---|
| `Gooseify-<version>-macos-arm64.dmg`, `-macos-x64.dmg`, `-windows-x64-setup.exe` | Players |
| `gooseify-<version>.jar` | The launcher, which downloads our mod from here |
| `calamus-intermediary-gen2-1.8.9.jar` | The launcher. Our copy of a file every install needs, so Ornithe's site may be down. CC0, so we may carry it |
| `built-client.json` | Every file the launcher installs, pinned by hash. Go live copies it |
| `client.json`, `client.json.sig` | The launcher, from when the version goes live: the list everyone gets now |
| `latest.json`, `*.app.tar.gz`, `*.sig` | Launchers updating themselves. Signed when the version goes live |

`assets/icon/make_icons.py` draws the pictures in the installers. After the build, look for a warning that it was "Built
again without Finder": that Mac installer works, but its window is plain. Running the job again usually brings it back.

## Updates

A launcher built with the update key looks for a newer one each time it opens, and again after each game. With Automatic
updates on, it checks the signature, installs the update and opens again. It tries a version once, never while the game
runs, and gives up when nothing has arrived for a minute. When new game files can't be downloaded, Play starts the
version that's already there and says so. A speed mod that can't be downloaded is left out the same way.

Beta 6 and older were built without a key, so their players install the next one by hand.

`node tools/updatetest.mjs` watches that happen on the computer it runs on, with a throwaway key and a launcher under
another name. It takes a few minutes. The Updates workflow runs it on Windows and a Mac when a pull request changes the launcher.

## The website

`site/` is the website, plain files with nothing to install. `.github/workflows/site.yml` puts it on GitHub Pages when
`main` changes and again when a version goes live, so the downloads and "New in" list are always the newest ones. The list
comes from the bold start of each point in `docs/releases/`. It needs Settings, Pages, Source set to "GitHub Actions" once.

It lives at [gooseify.dev](https://gooseify.dev), and the old address on github.io leads there. The domain is Settings, Pages,
Custom domain. Its DNS is at Cloudflare: GitHub's four `A` and four `AAAA` addresses for `gooseify.dev`, and `www` as a
`CNAME` to `g0osey99.github.io`. Leave them all on "DNS only". Through Cloudflare's proxy GitHub can't renew the certificate,
and browsers never open a `.dev` address without one.

To see it here: `node site/build.mjs`, then `python3 -m http.server --directory site/dist`. The speeds on it come from
`tools/bench/`; after a new run, `node site/bench.mjs results.txt` averages what it printed into the site.

## Discord

`tools/discord.mjs` holds the channels, rules and filters of our Discord server and makes the real one match, through our
bot. Its first lines say how. `tools/changelog.mjs` posts in #changelogs: the Changelog workflow runs it when `main` changes,
and the Go live workflow after a release. Each commit's title is a line there, so write it for players.

## Values the owner sets

In the repository's Settings, under Secrets and variables, Actions. The two signing secrets belong to the environment
`release` instead (Settings, Environments), with `main` as its only deployment branch. That way no other workflow or
branch can read them.

| Name | Kind | What it is | Without it |
|---|---|---|---|
| `GOOSEIFY_MSA_CLIENT_ID` | Variable | The Microsoft app's client ID | A tag's build stops |
| `GOOSEIFY_UPDATE_PUBLIC_KEY` | Variable | The contents of the `.pub` file below | A tag's build stops |
| `TAURI_SIGNING_PRIVATE_KEY` | Secret of `release` | The contents of the private key file | Go live stops |
| `TAURI_SIGNING_PRIVATE_KEY_PASSWORD` | Secret of `release` | Its password | Go live stops |
| `DISCORD_CHANGELOG_WEBHOOK` | Secret | Where changes are posted on Discord | Nothing is posted |

Go live also stops when the key isn't the one that belongs to the public key, as launchers would refuse what it signs.

Make the key once, on your own computer. Keep a copy of the file and its password somewhere that isn't this computer or
GitHub, such as a USB stick in a drawer. If it's lost, installed launchers can never update themselves again:

```bash
cd launcher && npx tauri signer generate -w ~/.gooseify/update.key
```

With the [GitHub CLI](https://cli.github.com), the rest is:

```bash
gh secret set TAURI_SIGNING_PRIVATE_KEY --env release --repo G0Osey99/Gooseify < ~/.gooseify/update.key
```

```bash
gh secret set TAURI_SIGNING_PRIVATE_KEY_PASSWORD --env release --repo G0Osey99/Gooseify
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
mods and writes the file. It stops when a mod's licence has changed since it was reviewed. A new Argentum, Extras, Cera
or Sarcio also needs a look at our video settings: [MOD.md](MOD.md) says what to check.
