# Working on the mod

`mod/` is one Fabric mod: Minecraft 1.8.9, Ornithe's feather names, Java 25. Read `docs/DESIGN.md` for how things look.

## Where things are

| Package | What |
|---|---|
| `gfx` | `Canvas` draws rounded boxes, text, icons, pictures and items in batches. `Theme` has every colour, `Icons` every icon (made by `tools/icons.py`). |
| `setting` | `Toggle`, `Slider`, `Choice`, `Colour`, `Key`, `Text`, and `Picks` for several choices in an order. The menu draws a control for each by its type. |
| `module` | `Module` is one feature. `Modules` holds them all and passes events on. |
| `hud` | `HudModule` is a module with a movable box, `TextHud` one with a value and a label. |
| `ui` | `Ui` is the toolkit (draw and handle in one call), `Menu` the window, `HudEditor`, `Notices`, `HomeScreen` the title screen. `CleanMenus` restyles the game's own buttons and backgrounds. |
| `config` | Profiles and settings on disk. Every setting is saved by itself; a module does nothing for it. |
| `hypixel` | Everything on `mod/core`, the stats engine: `StatsEngine` feeds it and shows what it finds, `HypixelMods` lists the modules, `StatsPage` is the menu's Stats page. |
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

`key` calls the open screen or the key bindings directly. To check a key that opens something, use `real-key N`, which
goes the way a real press does: Minecraft gives the same press to the screen it just opened.

That runs the mod by itself. To play the released jar with every speed mod, as the launcher installs it, which is also
what the build does on macOS and Windows:

```
./gradlew remapJar remapDevJar && node ../tools/playtest.mjs [script] [folder for pictures]
```
