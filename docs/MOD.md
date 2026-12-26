# Working on the mod

`mod/` is one Fabric mod: Minecraft 1.8.9, Ornithe's feather names, Java 25. Read `docs/DESIGN.md` for how things look.

## Where things are

| Package | What |
|---|---|
| `gfx` | `Canvas` draws rounded boxes, text, icons, pictures and items in batches. `Theme` has every colour, `Icons` every icon (made by `tools/icons.py`). |
| `setting` | `Toggle`, `Slider`, `Choice`, `Colour`, `Key`, `Text`, and `Picks` for several choices in an order. The menu draws a control for each by its type. |
| `module` | `Module` is one feature. `Modules` holds them all and passes events on. |
| `hud` | `HudModule` is a module with a movable box, `TextHud` one with a value and a label. |
| `ui` | `Ui` is the toolkit (draw and handle in one call), `Menu` the window, `HudEditor`, `Notices`, `HomeScreen` the title screen, `OptionsWindow` the game's options with the video settings (`VideoPage`) and shader packs (`ShadersPage`). `CleanMenus` restyles the game's own buttons and backgrounds. |
| `config` | Profiles and settings on disk. Every setting is saved by itself; a module does nothing for it. |
| `hypixel` | Everything on `mod/core`, the stats engine: `StatsEngine` feeds it and shows what it finds, `HypixelMods` lists the modules, `StatsPage` is the menu's Stats page. |
| `replay` | Replays. `Recorder` listens to what the server sends, `ReplayFile` is the file, `Playback` plays one as if a server sent it again, `Lens` is the camera, `Filming` makes a clip. `ReplaysPage` and `ReplayScreen` in `ui` are the list and the viewer. |
| `apps` | `AppSounds` records what other apps on the computer play, each by itself. Windows only, without any library: `WindowsSounds` talks to Windows itself. It knows nothing of the game. |
| `video` | `Mp4Writer` turns pictures and sound into an MP4, in plain Java. `AacEncoder` packs the sound, and `AacDecoder` reads back what it packed, nothing else. It knows nothing of the game. |
| `mixin` | Hooks into the game. They stay small: check `active()`, then call the module. |

## Adding a module

```java
public final class Zoom extends Module {
    private final Key key = key("key", "Zoom key", 46).group("Zoom");            // LWJGL key number
    private final Slider level = slider("level", "Zoom", 4, 1.5, 10, 0.5).unit("×").group("Zoom");

    public Zoom() {
        super("zoom", "Zoom", "Look closer while a key is held", Icons.ZOOM_IN, Category.VISUAL, true);
        keywords("optifine closer");   // more words to find it by
    }
}
```

Then add a constant to the right list (`HudMods`, `PvpMods`); its order there is its order in the menu.

- Hooks to override: `tick`, `frame`, `keyPressed`, `chat`, `worldChanged`, `onEnable`, `onDisable`. Anything else
  needs a mixin.
- `isOn()` is the player's choice, `active()` also respects `blockedOnHypixel(reason)`. Mixins ask `active()`.
- Ids are saved in profiles: never change one that has shipped. If mods have to be merged, or a default has to change for
  people who never touched it, `config/Migration.java` brings older profiles along.
- A share code holds only what the player changed, by its number in `assets/gooseify/share-codes.txt`. A new mod, setting
  or choice needs a line there, always at the end; `ShareCodeTest` says which. What isn't in a code gets today's default,
  so when a default changes, `Migration` also has to give older codes the one they were made with.
- A HUD sets `width` and `height` in `layout` and draws from 0, 0 in `draw`. With `sample` true it must show
  believable made-up content. Call `styled()` last in the constructor for the usual style settings and use `style()`.
- Players delete HUDs in the HUD editor, which switches the mod off. If the mod also does something else, give it a
  toggle for only the box and name it with `boxShownBy(toggle)`, so the rest stays on.
- Defaults matter more than options. Add a setting only if players really differ on it.

## Rules

- **Our own code.** Don't copy from GPL or closed clients. Knowing how a feature behaves is fine, their source isn't.
- **Hypixel.** Nothing that acts for the player, shows what the game hides, or gives an edge vanilla doesn't. If
  [its rules](https://support.hypixel.net/hc/en-us/articles/6472550754962-Hypixel-Allowed-Modifications) name it but it's
  fine elsewhere, call `blockedOnHypixel`. If they don't mention it, leave it on.
- **Fast.** HUDs draw every frame: no allocation-heavy work, disk or network there. Cache on `tick`.
- Argentum (the renderer) also changes `GameGui`, `ChatGui`, `PlayerTabOverlay`, `TextRenderer` and
  `GlStateManager`. Prefer `@Inject`, `@ModifyArg`, `@WrapOperation` to `@Redirect` and `@Overwrite`, which clash.
- Write a mixin target with its owner (`Lnet/minecraft/…;name(…)V`). Without one it works in `runClient` and fails in
  the released jar, where names are remapped. Only `tools/playtest.mjs` catches that.
- Argentum draws the whole tab list in one batch and holds back `GlStateManager`'s matrix changes until something is
  drawn. Draw nothing from inside the list, and after scaling around it read the matrix once
  (`GlStateManager.getFloat`), as `PlayerList.draw` does.
- Leave GL state as you found it, and change it only through `GlStateManager`.
- Draw into the game's render target, before it is shown. On Macs Slipstream then takes that picture straight to the
  screen, so anything drawn to the window afterwards is never seen.

## Replays

- The recorder only listens. It never sends, delays or changes anything between the game and the server, which Hypixel
  doesn't allow.
- What it writes is the packets as they came, and what the player did themself (`Self`), which no server sends back. Every
  few seconds of it are packed together, so a crash loses little.
- Going back starts from the last `Playback.Place` before that moment, a copy of the world without its blocks, and plays
  quickly from there. Blocks are put back one change at a time.
- Everything drawn or heard while a replay is on asks `Playback.now()`. The Hypixel mods stay out of it: a replay is no game.
- A clip has its own clock. While `Filming.on()`, the game's time, frame limit and sounds follow the clip, so it comes out
  smooth on a slow computer too. It's drawn into its own render target, never the window's.
- The free camera works in a replay only. Hypixel allows it there and not in a live game.
- Other players are always seen late: by the ping, and by the three ticks Minecraft takes to move them. Through someone
  else's eyes that puts their crosshair beside whoever they hit. So `Sights` reads their moves ahead and has each turn end
  when the server said it did, and `Trails` draws everybody else where they were on that player's screen.
  `Trails.late` has the numbers, which were measured with two and three games playing each other over slow connections.
- A server passes on where others look in steps of 1.4 degrees, and not at all for small turns. What they hit, place and mine says
  more, so `Aims` turns their view onto that, by 12 degrees at most, and `Pings` works out from their hits how late they saw others.
- The player who recorded is exact. `Glance` has the mouse in every frame, and `Packets.OWN` what their own game did before the
  server said so, like a block that's there the moment they click. In their own view everything goes by the steps of their
  game (`Steps`), and not by when packets came.
- Other apps' sound is in the same file: `Overheard` captures it, `Tape` packs it, `Tapes` finds and mixes it, `Speaker` plays it in the
  viewer, and `Mixer` puts it into a clip. Each app is by itself, so it can be switched off later. It's off until the player
  switches it on. These settings are `everywhere()`: the same in every profile, so no change of profile and no shared one
  can switch it on.
- A server tells a player of a sound only within 16 blocks of them. So everywhere else `Noise` makes the sounds itself, out of
  what a replay does have: steps, falls, being hurt, blocks placed and mined, bows, explosions, chests, eating. `Told` knows what the
  server sent, so none is heard twice. A sound that only another player's own game got, like the ding of a kill, isn't in a
  replay at all.
- The mouse turns the camera like in the game, and `ReplayScreen` folds its controls away. While it looks through someone's
  eyes the mouse does nothing, and a movement key has to be held to leave, so nobody loses the view by accident.
- What the viewer remembers (field of view, flying speed, what's shown) is in `Viewing`. It's kept in `client.json`, not in a
  profile, so it's the same whichever profile a game switched to.
- Keys for the viewer are settings of `ReplayMod` marked `inReplays(false)`. They only clash with each other, with the
  keys that fly the camera, and with full screen and screenshots, never with keys for playing.

## Menus in place of Minecraft's

With "Clean menus" on, `Screens.inPlaceOf` swaps Minecraft's screens for ours as they open, whoever opens them. It only
knows Minecraft's exact classes, so a screen that another mod made from one stays as it is.

| Ours | Instead of |
|---|---|
| `PauseScreen` | the pause screen |
| `OptionsWindow`, with an `OptionPage` for each tab | options, sounds, controls, chat, skin, language, resource packs, snooper, and the video settings and shader packs of the mods around it |
| `ProgressWindow` | achievements and statistics |
| `DialogScreen` | death, disconnected, and yes-or-no questions such as opening a link |
| `ServersScreen`, `WorldsScreen`, `NewWorldScreen` | the server list with its three forms, the world list, creating a world |

In a world they are windows (`WindowScreen`), from the title screen whole pages (`FullScreen`). A question on top is a
`Sheet`. Loading, connecting and building terrain keep Minecraft's screens, which do real work, and only look like ours
(`WaitingScreensMixin`, `ProgressRendererMixin`). Containers, books, signs and the superflat and customised world editors are
Minecraft's.

Words that Minecraft has come from its own language files through `Words`, in our writing. Only what it has no words for
is English.

`AccountMenu` in the corner of `HomeScreen` switches, adds and removes accounts, through `Accounts` and the launcher (see
[ARCHITECTURE.md](ARCHITECTURE.md)). It's only there, because a server knows you by the account you joined with. A game
the launcher didn't start, as with `runClient`, just says who is signed in.

## Video Settings, and when Argentum, Extras, Cera or Sarcio update

`VideoPage` opens in place of Argentum's own screen. The settings stay Argentum's: `VideoSettings` reads the same lists
its screen is made from, so what those mods add or remove shows up by itself. Where a setting is and what it's called is
ours, in [`video-settings.txt`](../mod/src/main/resources/assets/gooseify/video-settings.txt), because four mods' lists
side by side are hard to find anything in. If an update changes more than that, ours logs an error and Argentum's opens
instead, so nobody is left without video settings. "Clean menus" off always opens Argentum's.

"Back to default" means what a new install has. The mods' settings are asked of a new, untouched copy of their config.
Minecraft's own can't be, since a second `GameOptions` would take the keys, so those are in `VideoSettings.STARTS`, with what
the launcher sets first (`SEEDS` in `tools/channel.mjs`), and in `Defaults` for the other pages. A setting without a known
default has no arrow.

Shader packs are Cera's, and its "shader_packs" page only opens a screen of its own. `ShadersPage` stands in for that
one, and for the key that opens it in the game. `Shaders` gets the packs, and the settings each pack brings, from Cera's
classes. If those change, the page logs an error and shows a button that opens Cera's screen. Changing a pack's setting
does nothing until the shaders load again, and that takes a while, so `ShadersPage` collects the changes until Apply or
until the pack's settings close.

When one of the four gets a new version in `tools/channel.mjs`:

1. For Argentum, set the same `argentum_version` in `gradle.properties` (`VideoSettingsTest` compares them), and
   `celeritas_version` to the `celeritas-common` inside its jar, in `META-INF/jars`. For Cera, set the same
   `cera_version`.
2. `./gradlew build`. It fails if a class we use changed, and `VideoSettingsTest` or `ShadersTest` if a hidden part of one did.
3. Run the playtest below. It gives every setting another value and back, and fails if Argentum's screen opened. In a new
   folder (`GOOSEIFY_DATA`), as on CI, it also fails if a setting starts with something else than its default.
4. Give every new setting a line in `video-settings.txt`. Until then it's at the end of its mod's page under "Other",
   and `video list` in a script, which the playtest has, fails and names it.
5. For Cera, turn on a shader pack that has settings, change one and press Apply. CI only looks at that page, because its
   machines have no graphics card.

## Checking a change in the real game

`src/dev` has a harness that plays a script and takes pictures. It never ships.

```
./gradlew runClient -Pgooseify.script=/abs/script.txt -Pgooseify.shots=/abs/folder -Pgooseify.timeout=80
```

One command a line; `Harness.run` lists them all. For example:

```
world flat
inworld
on cps
set cps format "brackets"
shot hud
menu
press 495 222
release
shot settings
quit
```

For Hypixel, `hypixel` starts the stats engine on made-up players with no network, `bedwars` sets up a game, and
`receive &7some chat` sends a line as the server would. `bridge` sets up a Bridge duel.
`pregame <map>`, `bedwars` and `game-time <seconds>` show a Bed Wars game at that moment, away from any generator.

`skin <player or me> <marks|full|glass> [slim]` dresses a made-up player in a skin with an outer layer. `screenshot` takes one
the way F2 does, and `screenshot-click Copy` clicks that word in the chat line it gives. That replaces your clipboard.

`busy <players>` sends players who run, swing and build, the way a server would. `replay` does things in a replay that's
being watched (`Watching` lists them): `replay to 12000`, `replay around Duck`, `replay film 3000 9000 1 WIDE` and then
`filmed`, which waits for the clip. `listen <file>` and `listen end` write down every sound, and where it was from the ears.
`apps Spotify Discord` makes up two apps that play a tone each, to record on any computer, and `speaker <file>` writes down how far
they are from the picture in the viewer. `apps-real` checks that a replay listens to the computer's own apps, on Windows.

`key` calls the open screen or the key bindings directly. To check a key that opens something, use `real-key N`, which
goes the way a real press does: Minecraft gives the same press to the screen it just opened.

That runs the mod by itself. To play the released jar with every speed mod, as the launcher installs it, which is also
what the build does on macOS and Windows:

```
./gradlew remapJar remapDevJar && node ../tools/playtest.mjs [script] [folder for pictures]
```

It plays as Goose, without Microsoft. Each account added in the game is the next of Duck and Swan, after two seconds.
