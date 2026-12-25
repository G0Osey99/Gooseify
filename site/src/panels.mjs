import { each, esc, goose, icon } from './html.mjs'
import { CATEGORIES } from './modules.mjs'

// The client's own panels, rebuilt in HTML from its source: same sizes, colours, words and sample players.
// The players are made up, and none of the names belongs to a Minecraft account.

/** Faces of our own, eight pixels a side. */
const FACES = {
  goose: 'wwwwwwww wwwwwwww wwwwwwww wkwwwwkw wwwoowww wwooooww wwwoowww sswwwwss',
  mallard: 'nnnnnnnn nnnnnnnn nnnnnnnn nknnnnkn nnnyynnn nnyyyynn nnnyynnn wwwwwwww',
  hen: 'bbbbbbbb bbddddbb bddddddb bkttttkb bttoottb bttoottb bttttttb ddbbbbdd',
  swan: 'wwwwwwww wwwwwwww wkkwwkkw wkkwwkkw wwkrrkww wwrrrrww wwwrrwww wwwwwwww',
  gander: 'gggggggg ggssssgg gssssssg gksssskg gssoossg gsoooosg ggsoosgg gggggggg',
}
const face = (name) =>
  `<svg class="face" viewBox="0 0 8 8" width="16" height="16" aria-hidden="true">${each(FACES[name].split(' '), (row, y) => each([...row], (c, x) => `<path class="px-${c}" d="M${x} ${y}h1v1h-1z"/>`))}</svg>`

const mini = `<svg class="star" viewBox="0 0 24 24" aria-hidden="true"><path d="M11.525 2.295a.53.53 0 0 1 .95 0l2.31 4.679a2.123 2.123 0 0 0 1.595 1.16l5.166.756a.53.53 0 0 1 .294.904l-3.736 3.638a2.123 2.123 0 0 0-.611 1.878l.882 5.14a.53.53 0 0 1-.771.56l-4.618-2.428a2.122 2.122 0 0 0-1.973 0L6.396 21.01a.53.53 0 0 1-.77-.56l.881-5.139a2.122 2.122 0 0 0-.611-1.879L2.16 9.795a.53.53 0 0 1 .294-.906l5.165-.755a2.122 2.122 0 0 0 1.597-1.16z"/></svg>`

/** Bed Wars stars in Hypixel's colours for the level. */
function stars(n) {
  const digits = String(n)
  if (n >= 1100) return `<span class="c-grey">[</span><span class="c-white">${digits}</span><span class="c-grey">${mini}]</span>`
  if (n >= 1000) {
    const run = ['gold', 'yellow', 'green', 'aqua']
    return `<span class="c-red">[</span>${each([...digits], (d, i) => `<span class="c-${run[i]}">${d}</span>`)}<span class="c-pink">${mini}</span><span class="c-purple">]</span>`
  }
  return `<span class="c-${['grey', 'white', 'gold', 'aqua', 'dgreen', 'daqua'][Math.floor(n / 100)]}">[${digits}${mini}]</span>`
}
const ratio = (v) => (v == null ? '<span class="c-dim">-</span>' : `<span class="c-${v < 1 ? 'dim' : v < 3 ? 'text' : v < 5 ? 'warm' : v < 10 ? 'hot' : 'bad'}">${v.toFixed(2)}</span>`)
const pinged = (v) => (v == null ? '' : `<span class="c-${v < 100 ? 'good' : v < 200 ? 'warm' : 'bad'}">${v} ms</span>`)

const PLAYERS = [
  { team: 'b', name: 'YouAndTheGoose', face: 'goose', me: true, stars: 214, fkdr: 2.53, mfkdr: 2.96, wlr: 1.49, finals: '4,120', wins: '1,310', ws: 4, ping: 34 },
  { team: 'b', name: 'PondPatroller', face: 'mallard', stars: 96, fkdr: 1.03, mfkdr: 1.19, wlr: 0.77, finals: '610', wins: '240', ws: 0, ping: 24 },
  { team: 'g', name: 'DowntimeDuck', face: 'hen', stars: 59, fkdr: 0.64, mfkdr: 0.74, wlr: 0.47, finals: '210', wins: '70', ws: '?', ping: 236 },
  { team: 'g', name: 'TwoBlocksWide_', face: 'gander', nick: true, ping: 480 },
  { team: 'r', name: 'VoidWaddler', face: 'swan', stars: 1184, fkdr: 13.06, mfkdr: 15.24, wlr: 4.36, finals: '51,200', wins: '9,640', ws: 37, ping: 61, tag: ['S', 'gold', 'Sniper'] },
  { team: 'r', name: 'MidIsMine_404', face: 'mallard', stars: 404, fkdr: 4.12, mfkdr: 4.81, wlr: 1.62, finals: '9,880', wins: '2,110', ws: 6, ping: 118 },
  { team: 'y', name: 'GanderGambit', face: 'gander', stars: 1036, fkdr: 7.49, mfkdr: 8.77, wlr: 2.8, finals: '22,100', wins: '4,810', ws: 12, ping: 204, tag: ['CH', 'bad', 'Confirmed cheater'] },
  { team: 'y', name: 'MossyMallard_3', face: 'hen', stars: 146, fkdr: 1.1, mfkdr: 1.32, wlr: 0.85, finals: '1,220', wins: '400', ws: 1, ping: 73 },
]
const TEAMS = { b: 'Blue', g: 'Green', r: 'Red', y: 'Yellow' }
const tag = (p) => (p.tag ? `<abbr class="c-${p.tag[1]}" title="${p.tag[2]}">${p.tag[0]}</abbr>` : '')
const team = (p) => `<abbr class="team" title="${TEAMS[p.team]} team">${p.team.toUpperCase()}</abbr>`

/** What holding Tab shows. */
export const playerList = () => `
<div class="hud list-panel" role="region" aria-label="Gooseify's player list" tabindex="0">
  <p class="list-head"><span class="c-aqua">You are playing Bed Wars</span></p>
  <table>
    <thead><tr><th scope="col">Player</th><th scope="col">Stars</th><th scope="col">FKDR</th><th scope="col">MFKDR</th><th scope="col">WLR</th><th scope="col">WS</th><th scope="col">Ping</th><th scope="col" class="left">Tags</th></tr></thead>
    <tbody>${each(PLAYERS, (p) => `
      <tr class="t-${p.team}${p.me ? ' me' : ''}"><th scope="row"><span class="who">${face(p.face)}${team(p)} ${p.name}</span></th>${
        p.nick
          ? `<td><span class="nick">Nick</span></td><td></td><td></td><td></td><td></td>`
          : `<td>${stars(p.stars)}</td><td>${ratio(p.fkdr)}</td><td>${ratio(p.mfkdr)}</td><td>${p.wlr.toFixed(2)}</td><td>${p.ws === '?' ? '<span class="c-dim">?</span>' : p.ws}</td>`
      }<td>${pinged(p.ping)}</td><td class="left">${tag(p)}</td></tr>`)}
    </tbody>
  </table>
  <p class="list-foot"><span><b class="c-bad">CH</b> Urchin: Confirmed cheater</span> <span><b class="c-gold">S</b> Urchin: Sniper</span></p>
</div>`

/** The table that stays on screen, by team. */
export const playerTable = () => {
  const teams = [['r', 'bed', '8.59', 'hot'], ['y', 'user', '4.30', 'warm'], ['b', 'bed', '1.78', 'text'], ['g', 'x', '0.64', 'dim']]
  const rows = ['VoidWaddler', 'MidIsMine_404', 'YouAndTheGoose', 'PondPatroller', 'GanderGambit', 'MossyMallard_3', 'DowntimeDuck', 'TwoBlocksWide_'].map((n) => PLAYERS.find((p) => p.name === n))
  return `
<div class="hud table-panel">
  <p class="hud-title">${icon('swords')} <b>Bed Wars</b> <span>8 players</span></p>
  <p class="hud-line"><span>Average</span> <b>${stars(448)}</b> <span><i class="c-warm">4.28</i> FKDR</span> <i class="c-bad">2 tagged</i> <i class="c-gold">1 nicked</i></p>
  <p class="hud-line"><span>Teams</span> ${each(teams, ([t, i, v, c]) => `<span class="t-${t}"><b class="team">${t.toUpperCase()}</b> <span class="standing" data-team="${t}" data-now="${i}">${each(['bed', 'user', 'x'], (k) => icon(k, 14))}</span> <i class="c-${c}">${v}</i></span>`)}</p>
  <table>
    <thead><tr><th scope="col">Player</th><th scope="col">Stars</th><th scope="col">FKDR</th><th scope="col">WLR</th><th scope="col">WS</th></tr></thead>
    <tbody>${each(rows, (p) => `<tr class="t-${p.team}${p.me ? ' me' : ''}${p.team === 'g' ? ' out' : ''}" data-player="${p.name}"><th scope="row">${team(p)} <span class="name">${p.name}</span></th>${p.nick ? '<td><span class="nick">Nick</span></td><td></td><td></td><td></td>' : `<td>${stars(p.stars)}</td><td>${ratio(p.fkdr)}</td><td>${p.wlr.toFixed(2)}</td><td>${p.ws}</td>`}</tr>`)}</tbody>
  </table>
</div>`
}

export const sessionPanel = () => `
<div class="hud session-panel">
  <p class="hud-title">${icon('trophy')} <b>Session</b> <span data-at="played">3:14:09, 17 games</span></p>
  <table>
    <thead><tr><td></td><th scope="col">Session</th><th scope="col">Overall</th></tr></thead>
    <tbody>${each([['FKDR', '3.29', '2.53'], ['WLR', '1.83', '1.49'], ['BBLR', '2.71', '1.99']], ([k, a, b]) => `<tr><th scope="row">${k}</th><td class="c-good" data-at="${k.toLowerCase()}">${a}</td><td class="c-soft">${b}</td></tr>`)}
    ${each([['Finals', '46 / 14'], ['Wins', '11 / 6'], ['Beds', '19 / 7']], ([k, a]) => `<tr><th scope="row">${k}</th><td data-at="all-${k.toLowerCase()}">${a}</td><td></td></tr>`)}</tbody>
  </table>
</div>`

export const gamePanel = () => `
<div class="hud game-panel">
  <p class="hud-title">${icon('bed')} <b>Game</b> <span data-at="time" data-count="up" data-from="684">11:24</span></p>
  <p class="hud-line"><span>Next</span> <b data-at="next">Emerald II</b> <i data-at="next-in" data-count="down" data-from="36">0:36</i></p>
  <p class="hud-line"><span>Kills <i data-at="kills">6</i></span> <span>Finals <i data-at="finals">3</i></span> <span>Beds <i data-at="beds">2</i></span></p>
  <p class="hud-line gen"><i class="c-diamond">Diamond</i> <span>II</span> <i data-at="diamond-in" data-count="down" data-from="18" data-loop="23">18s</i></p>
  <p class="hud-line gen"><i class="c-emerald">Emerald</i> <span data-at="emerald-tier">I</span> <i data-at="emerald-in" data-count="down" data-from="34" data-loop="55">34s</i></p>
</div>`

export const resourcesPanel = () => `
<div class="hud resources-panel" aria-label="Resources">${each([['iron', 'Iron', 48], ['gold', 'Gold', 12], ['diamond', 'Diamonds', 4], ['emerald', 'Emeralds', 2]], ([c, name, n]) => `<span><span class="gem gem-${c}">${icon('gem')}</span><span class="sr">${name} </span><span data-at="${c}">${n}</span></span>`)}</div>`

export const upgradesPanel = () => `
<div class="hud upgrades-panel"><span>Sharpness</span><span>Prot II</span><span data-at="haste">Haste I</span><span>Forge II</span><span class="c-warm" data-at="trap">Alarm</span></div>`

export const alertPanel = (name = 'triangle-alert', title = 'Trap set off', detail = 'An enemy walked into your base', tone = 'gold', more = '') => `
<div class="hud alert-panel"${more}><span class="c-${tone}">${icon(name, 20)}</span><p><b>${title}</b><span>${detail}</span></p></div>`

/** The controls under a replay, from the 1.1 beta. */
export const replayBar = () => {
  const marks = [[9, 'good'], [21, 'good'], [27, 'bad'], [38, 'good'], [52, 'warn'], [55, 'good'], [71, 'good'], [83, 'warn'], [92, 'good']]
  const button = (name, on = '') => `<span class="tool${on}">${icon(name, 17)}</span>`
  return `
<div class="hud replay" role="img" aria-label="The controls of a replay: a timeline with the kills, beds and deaths marked, whose eyes you see through, play and pause, and the button for a clip">
  <div class="replay-line"><b>5:12</b><svg viewBox="0 0 100 32" preserveAspectRatio="none" aria-hidden="true"><rect class="rail" y="14" width="100" height="4"/><rect class="part" x="46" y="8" width="14" height="16"/><rect class="gone" y="14" width="53" height="4"/>${each(marks, ([x, tone]) => `<rect class="mark-${tone}" x="${x}" y="2" width=".34" height="8"/>`)}<rect class="end" x="46" y="8" width=".34" height="16"/><rect class="end" x="59.7" y="8" width=".34" height="16"/></svg><i></i><span>9:48</span></div>
  <div class="replay-tools">
    <div><span class="replay-modes"><b>Eyes</b><span>Around</span><span>Free</span></span><span class="replay-who">${face('goose')}YouAndTheGoose${icon('chevron-up', 13)}</span>${button('video')}</div>
    <div>${button('skip-back')}${button('step-back')}${button('rewind')}<span class="tool go">${icon('pause', 18)}</span>${button('fast-forward')}${button('step-forward')}${button('skip-forward')}</div>
    <div><span class="replay-rate">0.5x${icon('chevron-down', 13)}</span>${button('scissors', ' on')}${button('flag')}${button('eye')}${button('circle-question-mark')}${button('x')}</div>
  </div>
</div>`
}

export const keystrokes = () => `
<span class="keys" aria-hidden="true"><kbd data-key="KeyW" class="k-w">W</kbd><kbd data-key="KeyA">A</kbd><kbd data-key="KeyS">S</kbd><kbd data-key="KeyD">D</kbd><kbd data-button="0" class="k-m">LMB</kbd><kbd data-button="2" class="k-m">RMB</kbd><kbd data-key="Space" class="k-s"><i></i></kbd></span>`

const LIVE = ['fps', 'cps', 'keystrokes', 'clock', 'session-time', 'crosshair']

/** The Right Shift menu, with every mod in the client. */
export const menu = (mods, version) => `
<div class="menu" id="menu" data-menu>
  <div class="menu-side" aria-hidden="true">
    <p class="menu-brand"><span>${goose(20)}</span>Gooseify</p>
    <ul>${each([['layout-grid', 'Mods'], ['play', 'Play'], ['chart-no-axes-column', 'Stats'], ['layers', 'Profiles'], ['settings', 'Settings']], ([i, t], n) => `<li${n ? '' : ' class="on"'}>${icon(i)}${t}</li>`)}</ul>
    <p class="menu-move">${icon('move')}Move HUDs</p>
    <p class="menu-version">Version ${version}</p>
  </div>
  <div class="menu-main">
    <div class="menu-top">
      <h2>Mods</h2>
      <label class="search">${icon('search')}<span class="sr">Search the mods</span><input type="search" placeholder="Search" autocomplete="off" spellcheck="false" data-search></label>
    </div>
    <div class="tabs" role="group" aria-label="Show">${each(['All', 'On', ...CATEGORIES], (c, n) => `<button type="button" data-filter="${c}" aria-pressed="${n === 0}">${c}</button>`)}</div>
    <div class="menu-scroll" tabindex="0" role="region" aria-label="Mods">
      <ul class="mods">${each(mods, (m) => `
        <li data-mod="${m.id}" data-category="${m.category}"${LIVE.includes(m.id) ? ' data-live' : ''}><label>${icon(m.icon, 20)}<input type="checkbox" role="switch" aria-label="${esc(m.title)}"${m.on || m.id === 'clock' ? ' checked' : ''}><b>${esc(m.title)}</b><span>${esc(m.about)}</span></label></li>`)}
      </ul>
      <p class="none" hidden>No mod matches</p>
    </div>
  </div>
</div>`

/** The launcher's home page. */
export const launcher = (version, notes) => `
<div class="launcher" role="img" aria-label="The launcher's home page, ready to play, with the Hypixel ping and what's new">
  <div class="launcher-side">
    <p class="launcher-brand">${goose(24)}Gooseify</p>
    <ul>${each([['house', 'Home'], ['puzzle', 'Mods'], ['settings', 'Settings']], ([i, t], n) => `<li${n ? '' : ' class="on"'}>${icon(i)}${t}</li>`)}</ul>
    <p class="account">${face('goose')}<span>YouAndTheGoose<small>Microsoft account</small></span></p>
  </div>
  <div class="launcher-main">
    <div class="play">
      ${goose(300, 0.6)}
      <p>Minecraft 1.8.9, Gooseify ${version}</p>
      <p class="ready">Ready</p>
      <p>Signed in as YouAndTheGoose</p>
      <span class="play-button">${icon('play', 18)}Play</span>
    </div>
    <div class="server"><p><b>Hypixel</b><span>mc.hypixel.net</span></p><p class="ping"><span>Ping</span><b class="c-good">34 ms</b></p><span class="btn small">Play on Hypixel</span></div>
    ${notes.length ? `<div class="notes"><p><b>New in ${version.replace(/.*beta\./, 'beta ')}</b></p><ul>${each(notes, (n) => `<li>${esc(n)}</li>`)}</ul></div>` : ''}
  </div>
</div>`
