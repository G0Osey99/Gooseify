// One small Bed Wars game for the HUDs to show, at the speed a real one runs. The website plays it, and so do the
// films. draw(t) says how everything looks t seconds in, whatever came before, so it can start, stop and jump.
// It begins as panels.mjs draws the panels. The players are made up.

/** How long it lasts, with the fade back to the start. */
export const LENGTH = 48

const between = (n, low, high) => Math.min(Math.max(n, low), high)
const clock = (s) => `${Math.floor(s / 60)}:${String(Math.floor(s % 60)).padStart(2, '0')}`
/** The value in force at t, from [[since, value], …]. */
const now = (steps, t) => steps.findLast(([at]) => t >= at)
/** Seconds left of something that comes round again. */
const round = (first, every, t) => Math.ceil(t < first ? first - t : every - ((t - first) % every))

const BACK = LENGTH - 0.9
const START = 684, NEXT = 36
const KILLS = [[-9, 6], [6, 7], [20, 8], [38, 9]]
const FINALS = [[-9, 3], [14, 4], [24, 5], [35, 6], [42, 7]]
const BEDS = [[-9, 2], [29, 3]]
const DIAMONDS = [[-9, 4], [9, 3], [19, 5], [27, 1], [41.5, 3]]
const EMERALDS = [[-9, 2], [24, 4], [31, 0], [36, 2]]
const TRAP = [[-9, 'Alarm'], [0.6, ''], [9, 'Alarm']]
const HASTE = [[-9, 'Haste I'], [27, 'Haste II']]
const OUT = { MossyMallard_3: 14, GanderGambit: 24, VoidWaddler: 35, MidIsMine_404: 42 }
/** What each team's icon says: a bed, players left without one, or nobody. */
const STANDING = { r: [[-9, 'bed'], [29, 'user'], [42, 'x']], y: [[-9, 'user'], [24, 'x']] }
const WON = 42
/** When each alert is on screen. The first one is already there when it starts. */
const ALERTS = { trap: [-9, 4.2], bed: [29, 33.6] }
/** Moments worth a sound in a film. */
export const MOMENTS = [[0.6, 'trap'], [6, 'kill'], [9, 'buy'], [14, 'final'], [20, 'kill'], [24, 'final'], [27, 'buy'], [29, 'bed'], [35, 'final'], [38, 'kill'], [42, 'final']]

/** What a forge has made by t, less what was spent. */
const made = (from, each, spent, t) => from + Math.floor(t / each) - spent.reduce((sum, [at, n]) => sum + (t >= at ? n : 0), 0)

export function match(root) {
  const $ = (selector) => root.querySelector(selector), at = (name) => $(`[data-at="${name}"]`)
  const said = new Map()
  /** Only touches the page when something is different. */
  const put = (el, key, value, write) => {
    if (!el) return
    const seen = said.get(el) ?? said.set(el, {}).get(el)
    if (seen[key] === value) return
    seen[key] = value
    write(value)
  }
  const text = (name, value, el = at(name)) => put(el, 'text', String(value), (v) => { el.textContent = v })
  const show = (el, amount) => put(el, 'show', amount.toFixed(2), (v) => { el.style.opacity = v })
  /** A number that has just changed fades in over a sixth of a second. */
  const step = (name, steps, t, write = (v) => v) => {
    const [since, value] = now(steps, t)
    text(name, write(value))
    show(at(name), since < 0 ? 1 : between((t - since) / 0.16, 0.25, 1))
  }
  const alerts = [...root.querySelectorAll('[data-alert]')], panels = [...root.querySelectorAll('.hud:not([data-alert])')]

  return function draw(time) {
    const through = ((time % LENGTH) + LENGTH) % LENGTH
    // It fades out over the last game's end and in on the start of the next.
    const fade = through < LENGTH - 1.8 ? 1 : between(Math.abs(through - BACK) / 0.5 - 0.6, 0, 1)
    const t = through < BACK ? through : 0
    text('time', clock(START + t))
    const left = NEXT - t
    text('next', left > 0 ? 'Emerald II' : 'Diamond III')
    text('next-in', clock(Math.ceil(left > 0 ? left : left + 360)))
    text('diamond-in', `${round(18, 23, t)}s`)
    text('emerald-tier', left > 0 ? 'I' : 'II')
    text('emerald-in', `${round(34, 40, t)}s`)
    step('kills', KILLS, t)
    step('finals', FINALS, t)
    step('beds', BEDS, t)

    text('iron', made(48, 0.7, [[9, 40], [27, 24]], t))
    text('gold', made(12, 4, [[20.5, 12]], t))
    step('diamond', DIAMONDS, t)
    step('emerald', EMERALDS, t)
    step('haste', HASTE, t)
    put(at('trap'), 'hidden', !now(TRAP, t)[1], (v) => { at('trap').style.visibility = v ? 'hidden' : '' })

    const finals = now(FINALS, t)[1] + 43, beds = now(BEDS, t)[1] + 17, wins = t >= WON ? 12 : 11
    text('played', `3:${clock(849 + t)}, ${wins + 6} games`)
    step('fkdr', FINALS, t, () => (finals / 14).toFixed(2))
    step('bblr', BEDS, t, () => (beds / 7).toFixed(2))
    step('wlr', [[-9, 11], [WON, 12]], t, (n) => (n / 6).toFixed(2))
    text('all-finals', `${finals} / 14`)
    text('all-beds', `${beds} / 7`)
    text('all-wins', `${wins} / 6`)

    for (const [name, when] of Object.entries(OUT)) {
      const row = $(`[data-player="${name}"]`)
      put(row, 'out', t >= when, (v) => row.classList.toggle('out', v))
    }
    for (const [team, steps] of Object.entries(STANDING)) {
      const cell = $(`[data-team="${team}"]`)
      put(cell, 'standing', now(steps, t)[1], (v) => { cell.dataset.now = v })
    }
    for (const el of alerts) {
      const [from, to] = ALERTS[el.dataset.alert], seen = between(Math.min((t - from) / 0.18, (to - t) / 0.18), 0, 1)
      put(el, 'waiting', !seen, (v) => el.classList.toggle('waiting', v))
      put(el, 'lift', seen.toFixed(2), (v) => { el.style.translate = `0 ${((1 - v) * 8).toFixed(1)}px` })
      show(el, seen * fade)
    }
    for (const panel of panels) show(panel, fade)
  }
}
