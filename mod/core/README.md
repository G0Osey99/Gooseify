# Gooseify core

Gooseify's Hypixel engine in plain Java 25, with no Minecraft classes. `dev.gooseify.core.game.GooseifyCore` is the
only class the mod needs to drive.

Call everything from the client thread; `snapshot()` and `effects()` are safe from any thread. Nothing blocks except
`close()` and `newerRelease()`. Files go in the folder you give it; keys are only read from your settings supplier.

```java
// Settings is immutable: build a new one when the menu changes it. Bump keysSaved on every "save keys".
var core = GooseifyCore.create(gameDir.resolve("gooseify"), () -> settings, "1.0.0");
core.setSelf(username);

core.tick();                                   // once a client tick
core.tabList(entries);                         // TabEntry(name, uuid, formatted, ping); before sidebar()
core.sidebar(formattedLines, title);           // 1-4 times a second; empty list if there is none
boolean hide = core.chat(formattedLine, tick); // tick -1 if read from latest.log
core.chatBatchEnd();                           // after a tick's last chat line
core.title(title, subtitle);                   // once per title, not every frame it shows
core.floatingTexts(armorStands);               // FloatingText(x, z, text), twice a second
if (core.command(typed)) cancelSend();         // /gs
core.menuOpen(open);                           // cancels a pending requeue
core.serverChanged();                          // disconnect or world change
core.stalled(loading);                         // join lines that pile up aren't a party

for (Effect e : core.effects()) switch (e) {
    case Effect.Print p  -> showLocally(p.text());
    case Effect.Send s   -> sendChat(s.message());     // already limited to one a second
    case Effect.Notify n -> toast(n.title(), n.body(), n.color());
}
Snapshot now = core.snapshot();                // rebuilt each tick, immutable
var rows = order.sort(now.players(), Rows.Order.TEAM, now.playing(), millis);  // SteadyOrder, one per list
```

Also: `chatTagSender(line)` then `chatTag(name)` (poll up to 20 s) for the `[FKDR]` in front of chat;
`tabName(name, formatted)`; `hypixel()`, `notes()`, `encounters()`, `backup()`, `resetSession()` for the menu
(`backup()` reads and writes files: keep it off the client thread); `close()` on shutdown.

Text is Minecraft's: section-sign colour codes. Colours in `Tag` and `Notify` are `0xRRGGBB`.
Autoplay (GG, GL, requeue) is off until turned on in Settings.

Build and test: `gradle :core:test`.
