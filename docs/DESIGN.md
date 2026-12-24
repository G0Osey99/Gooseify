# Gooseify design

Same character as the overlay it grew from: quick, exact, a little competitive. Graphite and quiet everywhere, so the
content (stats, your game) is the only rich colour.

## Colour

| Token | Value | Use |
|---|---|---|
| `sidebar` | `#0f0f10` | navigation, the darkest surface |
| `window` | `#141415` | the page |
| `card` | `#19191b` | groups |
| `raised` | `#232325` | inputs, hovered and selected rows |
| `hairline` | `#ededed` at 8% | borders and row dividers |
| `text` / `soft` / `muted` | `#ededed` / `#a1a1a6` / `#909096` | primary / secondary / captions |
| `accent` | `#6cb4ff` | selected or switched on, and the one main action. Never decoration |
| `on-accent` | `#0a121f` | text on an accent fill |
| `good` / `bad` / `caution` | `#4cc38a` / `#f0625f` / `#f5a524` | meaning only |

No gradients, glows, coloured shadows or glass. Depth is surface steps and hairlines.

## Type, icons, space

- Inter, Medium for text and SemiBold for titles and names, tabular digits. Lucide icons in the muted colour.
- 14 body, 12 descriptions, 20 page titles. Sentence case. Never under 12 px.
- A 4 px grid. Radii nest: windows 12, controls 8, badges 4.
- Motion is 120 to 200 ms with one ease-out curve, and all of it stops under *Reduce motion*.

## Words

Plain and short. No exclamation marks, no trailing periods on labels. An empty state says what will appear and when.
An error says what happened and what to do next, in that order.

## In the game

The menu holds far more than the overlay's did, so it opens on a grid of mods with a search field and a few
categories, not a long list. A mod is a small tile: icon, name, a switch. Its settings open in the same window.

The game's options are one window too, with one search over all of them that also finds mods. A page has at most a screen
or two, in cards of a few settings that belong together under a heading. A setting says what it does for the player in
one short line, and only if its name doesn't: the rest is in its tip. Plain switches that need no line go two beside each
other. What nobody should have to touch comes last.

A setting that was changed has a small arrow left of its control that puts it back, and its page or mod a button that puts
all of them back. Neither is there while there's nothing to put back. One setting goes back at once, more than one only after
a question that says how many. The number beside a slider is a field: click it and type.

HUDs are one component: panel, optional header, rows. Every one of them, the scoreboard included, starts from the shared
style in Settings: a 70% opaque panel, so none looks heavier than its neighbours. A HUD gets no colours of its own, only
the switch to a style of its own. What covers the middle of the screen while a key is held, like the player list, is 94%
opaque.
