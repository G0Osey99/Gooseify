import { each, esc, goose, icon } from './html.mjs'
import { DISCORD, REPO } from './layout.mjs'
import { CATEGORIES } from './modules.mjs'
import * as panel from './panels.mjs'

const n = (v) => Math.round(v).toLocaleString('en-US')
const mb = (bytes) => `${(bytes / 1e6).toFixed(1)} MB`
const isBeta = ({ version }) => version.includes('-beta.')
/** A version in a sentence: "beta 15", or "version 1.0.0". */
const called = ({ version }) => (isBeta({ version }) ? version.replace(/^.*-beta\./, 'beta ') : `version ${version}`)
const capital = (text) => text[0].toUpperCase() + text.slice(1)

const FILES = [
  { id: 'mac-arm', file: 'macos-arm64.dmg', system: 'Mac with Apple silicon', hint: 'M1 or newer', os: 'mac' },
  { id: 'mac-intel', file: 'macos-x64.dmg', system: 'Mac with Intel', hint: 'macOS 11 or later', os: 'mac' },
  { id: 'windows', file: 'windows-x64-setup.exe', system: 'Windows', hint: 'Windows 10 or 11, 64-bit', os: 'windows' },
]
const fileUrl = (d, f) => `${REPO}/releases/download/v${d.release.version}/Gooseify-${d.release.version}-${f.file}`

/** On a phone, which can't open any of the files, site.js shows the first part in their place. */
const downloads = (d, link) => `
<div class="phone" data-phone hidden>
  <p><b>Gooseify needs a Windows PC or a Mac</b><span>Send yourself the link, then open it there.</span></p>
  <p class="actions"><button type="button" class="btn primary" data-share>Send the link</button><button type="button" class="btn" data-copy="${link('download/')}">Copy the link</button></p>
  <p class="fine" role="status" data-copied></p>
</div>
<ul class="files" data-files>${each(FILES, (f) => `
  <li data-os="${f.os}"><p><b>${f.system}</b><span>${f.hint}</span></p><a class="btn" href="${fileUrl(d, f)}" aria-label="Download for ${f.system}">${icon('download')}Download<span>${mb(d.release.files[f.file])}</span></a></li>`)}
</ul>`

/** One bar for the average, its darker part the slowest 1% of frames. */
const bar = (run, top) => `<svg class="bar" viewBox="0 0 100 10" preserveAspectRatio="none" aria-hidden="true"><rect class="avg" width="${((run.avg / top) * 100).toFixed(2)}" height="10"/><rect class="low" width="${((run.low1 / top) * 100).toFixed(2)}" height="10"/></svg>`

const chart = (bench, scene, who = Object.keys(bench.clients)) => {
  const top = Math.max(...bench.scenes.flatMap((s) => Object.values(s.runs).map((r) => r.avg)))
  return `
<table class="chart">
  <caption>${scene.title}<span>${scene.about}</span></caption>
  <colgroup><col class="col-name"><col><col class="col-avg"><col class="col-low"></colgroup>
  <thead><tr><th scope="col"><span class="sr">Client</span></th><td></td><th scope="col"><span class="sr">Average FPS</span></th><th scope="col"><span class="sr">FPS in the slowest 1% of frames</span></th></tr></thead>
  <tbody>${each(who, (id) => `<tr class="run-${id}"><th scope="row">${bench.clients[id]}</th><td class="track">${bar(scene.runs[id], top)}</td><td class="num"><b>${n(scene.runs[id].avg)}</b> FPS</td><td class="num low-num">${n(scene.runs[id].low1)} <span>low</span></td></tr>`)}</tbody>
</table>`
}

const compareTable = (clients, rows, link) => `
<div class="table-wrap">
<table class="versus">
  <caption class="sr">Gooseify beside ${clients.clients.join(', ')}</caption>
  <thead><tr><td></td><th scope="col" class="us">${goose(20)}Gooseify</th>${each(clients.clients, (c) => `<th scope="col">${c}</th>`)}</tr></thead>
  <tbody>${each(rows, (r) => `<tr><th scope="row">${r.label}</th><td class="us" data-who="Gooseify">${esc(r.us)}</td>${each(r.them, (t, i) => `<td data-who="${clients.clients[i]}">${esc(t)}</td>`)}</tr>`)}</tbody>
</table>
</div>`

const faqItem = (link) => (item) => `
<details><summary>${item.q}${icon('chevron-down')}</summary><p>${item.a.replaceAll('{download}', link('download/'))}</p></details>`

const hostTable = (hosts) => `
<table class="hosts">
  <caption class="sr">Every address Gooseify talks to</caption>
  <thead><tr><th scope="col">Address</th><th scope="col">What for</th><th scope="col">When</th></tr></thead>
  <tbody>${each(hosts, (h) => `<tr><th scope="row">${h.who}<span>${h.hosts.map((x) => `<i>${x}</i>`).join(', ')}</span></th><td>${h.why}</td><td>${h.when}</td></tr>`)}</tbody>
</table>`

/** What the beta has that the version on this page doesn't. It goes by itself once that version is out. */
const soon = ({ next, release }) => (!next || (!isBeta(release) && parseFloat(release.version) >= parseFloat(next.version)) ? '' : `
<section class="wrap section" id="beta">
  <div class="split-head">
    <h2>${next.title}</h2>
    <p class="lead">${next.about}</p>
  </div>
  ${panel.replayBar()}
  <ul class="next-mods">${each(next.mods, ([i, title, about]) => `<li>${icon(i, 20)}<b>${title}</b><span>${about}</span></li>`)}</ul>
  <p class="fine under">To try it: ${next.how}</p>
</section>`)

const home = (d) => (link) => {
  const bw = d.bench.scenes[0]
  const times = (bw.runs.gooseify.avg / bw.runs.vanilla.avg).toFixed(1)
  return `
<section class="hero" data-stage>
  <div class="wrap hero-grid">
    <div class="hero-text">
      <h1>The 1.8.9 client with nothing to hide</h1>
      <p class="lead">Free and open source, made for Bed Wars and duels.</p>
      <p class="actions"><a class="btn primary" href="${link('download/')}">${icon('download', 18)}Download</a><a class="btn" href="${REPO}">Read the code</a></p>
      <p class="fine">${capital(called(d.release))}, for macOS and Windows</p>
      <div class="live" data-live-huds hidden>
        <button type="button" class="drag" data-hud="keystrokes" aria-label="Keystrokes HUD. Move it with the arrow keys">${panel.keystrokes()}</button>
        <div class="readouts">
          <button type="button" class="drag readout" data-hud="fps" aria-label="FPS HUD. Move it with the arrow keys"><b data-fps>60</b> FPS</button>
          <button type="button" class="drag readout" data-hud="cps" aria-label="CPS HUD. Move it with the arrow keys"><b data-cps>0 | 0</b> CPS</button>
          <button type="button" class="drag readout" data-hud="clock" aria-label="Clock HUD. Move it with the arrow keys"><b data-clock>12:00</b></button>
          <button type="button" class="drag readout" data-hud="session-time" aria-label="Session time HUD. Move it with the arrow keys" hidden>Session <b data-session>0:00</b></button>
        </div>
        <p class="fine">These are live. <span class="by-mouse">Press W A S D, click, drag one,</span><span class="by-touch">Tap, drag one,</span> or switch them in the menu.</p>
        <p class="sr" aria-live="polite" data-said></p>
      </div>
    </div>
    ${panel.menu(d.mods, d.release.version.split('-')[0])}
  </div>
</section>

<section class="wrap section" id="stats">
  <div class="split-head">
    <h2>Know the lobby before the game starts</h2>
    <p class="lead">Hold Tab and everyone's stars, FKDR and winstreak are beside their name. The stats are part of the client, so nothing gets injected.</p>
  </div>
  ${panel.playerList()}
  <dl class="facts">
    <div><dt>Colour before numbers</dt><dd>Ratios run from grey to red, so the player to watch stands out without reading a thing.</dd></div>
    <div><dt>Tags if you want them</dt><dd>Turn on Urchin, Xadia or Watcher and reported cheaters and snipers are marked.</dd></div>
    <div><dt>Nicks stay nicks</dt><dd>A nicked player is marked as one. Gooseify never looks for who it is.</dd></div>
  </dl>
</section>

<section class="screen" id="hud" aria-labelledby="hud-title">
  <div class="screen-grid" data-match>
    <div class="at-words"><h2 id="hud-title">Everything you'd check, already on screen</h2><p class="lead">Generators, resources, upgrades and how tonight is going. Move, resize or switch off any of it.</p>
      <p class="playing" data-playing hidden><button type="button" class="btn small" data-play>${icon('pause', 16)}${icon('play', 16)}<span>Pause</span></button><span class="fine">A made-up game, at the speed of a real one</span></p></div>
    <div class="at-tl">${panel.playerTable()}</div>
    <div class="at-tr">${panel.sessionPanel()}</div>
    <div class="at-bl">${panel.upgradesPanel()}${panel.resourcesPanel()}</div>
    <div class="at-bc">${panel.alertPanel(undefined, undefined, undefined, undefined, ' data-alert="trap"')}${panel.alertPanel('bed', 'Red bed destroyed', 'Was iced by YouAndTheGoose!', 'gold', ' data-alert="bed"').replace('alert-panel', 'alert-panel waiting')}</div>
    <div class="at-br">${panel.gamePanel()}</div>
  </div>
</section>

<section class="wrap section" id="speed">
  <div class="split-head">
    <h2>${times} times the frames of vanilla</h2>
    <p class="lead">Measured on one Mac, in the same Bed Wars map with the same settings. The speed mods and Java 25 come with it.</p>
  </div>
  <dl class="rates">
    <div><dt>Vanilla 1.8.9</dt><dd>${n(bw.runs.vanilla.avg)}<span>FPS</span></dd></div>
    <div class="us"><dt>Gooseify</dt><dd>${n(bw.runs.gooseify.avg)}<span>FPS</span></dd></div>
  </dl>
  <div class="charts">${each(d.bench.scenes, (s) => chart(d.bench, s, ['vanilla', 'gooseify']))}</div>
  <p class="fine">Average of ${d.bench.rounds} runs on ${d.bench.machine}. The dark part of a bar is the slowest 1% of frames. Your numbers will differ, and on Windows the gap may be smaller. <a href="${link('compare/#method')}">How we measured</a></p>
</section>

<section class="wrap section privacy" id="privacy">
  <div class="stick">
    <h2>Nothing leaves your computer but the calls it needs</h2>
    <p class="lead">Gooseify has no server, no analytics and no account of its own. Besides the servers you join, this is every address it talks to.</p>
    <p><a class="more" href="${REPO}/search?q=https%3A%2F%2F&type=code">Check it in the code</a></p>
  </div>
  ${hostTable(d.hosts)}
</section>

<section class="wrap section" id="compare">
  <div class="split-head">
    <h2>Beside the other clients</h2>
    <p class="lead">Taken from each client's own pages on ${d.clients.date.replaceAll(' ', '&nbsp;')}. <a href="${link('compare/')}">Sources, and where they're ahead</a></p>
  </div>
  ${compareTable(d.clients, d.clients.rows.filter((r) => r.home), link)}
</section>

<section class="band" id="launcher">
  <div class="wrap launcher-grid">
    <div>
      <h2>One launcher sets it all up</h2>
      <ol class="steps">
        <li><b>Sign in</b>With the Microsoft account that owns Minecraft.</li>
        <li><b>Bring your settings</b>Keys, servers and resource packs, copied from Lunar, Badlion, Feather and others.</li>
        <li><b>Press Play</b>The game, Java and the mods install themselves and stay up to date.</li>
      </ol>
    </div>
    ${panel.launcher(d.release.version, d.news)}
  </div>
</section>

${soon(d)}
<section class="wrap section faq-home" id="questions">
  <div class="stick"><h2>Questions players ask</h2><p><a class="more" href="${link('faq/')}">All questions</a></p></div>
  <div class="answers">${each(d.faq.flatMap((g) => g.items).filter((i) => i.home), faqItem(link))}</div>
</section>

<section class="wrap section get" id="get">
  <h2>Get ${isBeta(d.release) ? called(d.release) : `Gooseify ${d.release.version}`}</h2>
  <div class="get-list"><img src="${link('img/goose-get.webp')}" width="288" height="411" alt="" loading="lazy" decoding="async">${downloads(d, link)}</div>
  <p class="fine" data-files>Your computer warns you the first time, because the app isn't signed yet. <a href="${link('download/#first-open')}">How to open it</a></p>
</section>`
}

const features = (d) => (link) => `
<div class="wrap page-head">
  <h1>${d.mods.length} mods in one menu</h1>
  <p class="lead">Press Right Shift in the game to open it. ${d.mods.filter((m) => m.on).length} are on from the start, and every one can be switched off.</p>
</div>
<section class="wrap" aria-label="All mods" data-mods>
  <div class="finder">
    <label class="search">${icon('search')}<span class="sr">Search the mods</span><input type="search" placeholder="Search" autocomplete="off" spellcheck="false" data-search></label>
    <div class="tabs" role="group" aria-label="Show">${each(['All', 'On', ...CATEGORIES], (c, i) => `<button type="button" data-filter="${c}" aria-pressed="${i === 0}">${c === 'On' ? 'On from the start' : c}</button>`)}</div>
  </div>
  ${each(CATEGORIES, (c) => `
  <section class="category" data-group><h2>${c}</h2><ul>${each(d.mods.filter((m) => m.category === c), (m) => `
    <li data-mod="${m.id}" data-category="${c}"${m.on ? ' data-on' : ''}>${icon(m.icon, 20)}<b>${esc(m.title)}</b><span>${esc(m.about)}</span></li>`)}</ul></section>`)}
  <p class="none" role="status" hidden>No mod matches</p>
</section>
<section class="screen flat">
  <div class="wrap trio">
    <h2>What Bed Wars gets</h2>
    <div class="trio-row">
      <figure><figcaption><b>Game</b>When each generator drops, the next event and your kills</figcaption>${panel.gamePanel()}</figure>
      <figure><figcaption><b>Session</b>Tonight's ratios beside your overall ones</figcaption>${panel.sessionPanel()}</figure>
      <figure><figcaption><b>Alerts</b>Your bed, traps, tagged players, potions running out</figcaption><div class="stack">${panel.alertPanel()}${panel.alertPanel('bed', 'Your bed is gone', 'Your Bed was iced by GanderGambit!', 'red')}${panel.alertPanel('shield-alert', 'GanderGambit is tagged', 'Urchin: Confirmed cheater', 'red')}</div></figure>
    </div>
  </div>
</section>
<section class="wrap section two">
  <div><h2>Beyond the mods</h2>
    <ul class="ticks">${each([
      ['Play page', 'Any Hypixel game two clicks away, with the ones you play most pinned on top. Press N in the game.'],
      ['HUD editor', 'Drag any HUD, resize it, and it snaps to the others.'],
      ['Replays', 'Record a game, watch it again from anyone\'s eyes or anywhere in the map, and make a video of the best part.'],
      ['Skins', 'Keep your skins in the launcher and change with a click, capes too.'],
      ['Profiles', 'A set of mods and places for each way you play, and one that comes on by itself in Bed Wars if you like. Copy one and a friend can paste it.'],
      ['Notes', 'Mark a player to avoid or to queue with, and see it the next time you meet.'],
      ['Import', 'Your old client\'s keys, servers and resource packs, copied over.'],
    ], ([a, b]) => `<li>${icon('check')}<b>${a}</b><span>${b}</span></li>`)}</ul></div>
  <div><h2>Left out on purpose</h2>
    <ul class="ticks no">${each([
      ['Anything that plays for you', 'No autoclicker, no reach. One key press sends one chat message, never more.'],
      ['Who is behind a nick', 'Gooseify marks a nick and stops there.'],
      ['Freelook and auto text on Hypixel', 'They work elsewhere. Hypixel forbids them, so they switch themselves off there.'],
      ['Ads and cosmetics', 'No shop and no capes.'],
    ], ([a, b]) => `<li>${icon('x')}<b>${a}</b><span>${b}</span></li>`)}</ul></div>
</section>`

const compare = (d) => (link) => `
<div class="wrap page-head">
  <h1>Gooseify beside the other clients</h1>
  <p class="lead">Everything about the others comes from their own pages, read on ${d.clients.date}. If something changed, <a href="${REPO}/issues">tell us</a> and we'll fix it.</p>
</div>
<section class="wrap">${compareTable(d.clients, d.clients.rows, link)}
  <p class="fine under">Badlion now opens through Lunar's launcher and shares its privacy policy, so it has no column of its own.</p>
</section>
<section class="wrap section two">
  <div><h2>Where the others are ahead</h2>
    <ul class="ticks plus">${each([
      ['Newer Minecraft', 'All three run the latest versions. Gooseify runs 1.8.9 and nothing else.'],
      ['Linux', 'All three have a Linux version. Gooseify doesn\'t yet.'],
      ['Cosmetics', 'All three offer them. We don\'t plan to.'],
      ['Age', `Gooseify is ${isBeta(d.release) ? 'in beta' : 'new'}, and its installers aren't signed yet.`],
    ], ([a, b]) => `<li>${icon('arrow-right')}<b>${a}</b><span>${b}</span></li>`)}</ul></div>
  <div><h2>Where Gooseify is ahead</h2>
    <ul class="ticks">${each([
      ['You can read all of our code', 'And build it yourself. OneClient\'s launcher is open too.'],
      ['It collects nothing', 'There is no server to send it to.'],
      ['Nothing is for sale', 'No ads, no shop, no subscription.'],
      ['Stats where you look', 'Stars, FKDR, winstreak and ping in Tab, in chat, above heads and on the HUD.'],
    ], ([a, b]) => `<li>${icon('check')}<b>${a}</b><span>${b}</span></li>`)}</ul></div>
</section>
<section class="band">
  <div class="wrap section-in" id="speed">
    <div class="split-head"><h2>Frame rates, measured</h2><p class="lead">Vanilla as Mojang ships it, Gooseify with its speed mods switched off, and Gooseify as you install it.</p></div>
    <div class="charts wide">${each(d.bench.scenes, (s) => chart(d.bench, s))}</div>
    <p class="fine">The dark part of a bar is the slowest 1% of frames, which is what a stutter feels like.</p>
  </div>
</section>
<section class="wrap section privacy" id="method">
  <div class="stick"><h2>How we measured</h2><p class="lead">You can repeat it. The <a href="${REPO}/tree/main/tools/bench">scripts</a> are in the repository.</p></div>
  <dl class="method">${each(d.bench.method, ([a, b]) => `<div><dt>${a}</dt><dd>${b}</dd></div>`)}</dl>
</section>
<section class="wrap section privacy" id="sources">
  <div class="stick"><h2>Sources</h2><p class="lead">Read on ${d.clients.date}.</p></div>
  <dl class="method">${each(d.clients.sources, (s) => `<div><dt>${s.client}</dt><dd class="links">${each(s.links, ([t, u]) => `<a href="${u}">${t}</a>`)}</dd></div>`)}</dl>
</section>`

const faq = (d) => (link) => `
<div class="wrap page-head"><h1>Questions and answers</h1><p class="lead">Something missing? Ask on <a href="${DISCORD}">Discord</a> or <a href="${REPO}/issues">GitHub</a>.</p></div>
${each(d.faq, (g) => `
<section class="wrap faq-group"><h2>${g.group}</h2><div class="answers">${each(g.items, faqItem(link))}</div></section>`)}`

const download = (d) => (link) => `
<div class="wrap page-head"><h1>Download Gooseify</h1><p class="lead">Version ${d.release.version}. Free, with no account to make besides the Microsoft one you play with.</p></div>
<section class="wrap">${downloads(d, link)}
  <p class="fine" data-files>Not sure which Mac you have? Open the Apple menu and choose About This Mac. If it says Chip, it's Apple silicon. <a href="${REPO}/releases">All versions</a></p>
</section>
<section class="wrap section two" id="first-open">
  <div data-os="mac"><h2>First time on a Mac</h2>
    <p>The app isn't signed with an Apple certificate yet, so macOS stops it once.</p>
    <ol class="steps">
      <li><b>Drag Gooseify to Applications</b>Then open it. macOS says it can't check the app; close that message.</li>
      <li><b>Open System Settings, Privacy &amp; Security</b>Scroll down to the line about Gooseify.</li>
      <li><b>Press Open Anyway</b>It opens normally from then on.</li>
    </ol></div>
  <div data-os="windows"><h2>First time on Windows</h2>
    <p>The installer isn't signed yet either, so SmartScreen asks first.</p>
    <ol class="steps">
      <li><b>Run the installer</b>Windows says it protected your PC.</li>
      <li><b>Press More info</b>The name of the file appears.</li>
      <li><b>Press Run anyway</b>The rest is a normal install.</li>
    </ol></div>
</section>
<section class="band"><div class="wrap section-in two">
  <div><h2>Then, in the game</h2>
    <ul class="ticks">${each([
      ['Right Shift opens the menu', 'Every mod, the HUD editor and your profiles.'],
      ['Add a Hypixel key for stats', 'Make one at <a href="https://developer.hypixel.net">developer.hypixel.net</a> and paste it under Stats.'],
      ['Hold Tab in a lobby', 'Everyone\'s stats fill in.'],
    ], ([a, b]) => `<li>${icon('check')}<b>${a}</b><span>${b}</span></li>`)}</ul></div>
  <div><h2>Or build it yourself</h2>
    <p>You need JDK 25, Node 24 and Rust.</p>
    <pre tabindex="0"><code>git clone ${REPO}
cd Gooseify/mod
./gradlew remapJar
cd ../launcher
npm install
npm run tauri dev</code></pre></div>
</div></section>`

const missing = () => (link) => `
<div class="wrap page-head lost"><img src="${link('img/goose-lost.webp')}" width="460" height="509" alt=""><h1>This page flew off</h1><p class="lead">The address is wrong or the page moved.</p><p><a class="btn" href="${link('')}">Go to the home page</a></p></div>`

export const pages = (d) => [
  { path: '', title: 'Gooseify', about: 'A free, open-source Minecraft 1.8.9 client for Bed Wars and duels. Stats in Tab, 61 mods, no ads and no tracking. For macOS and Windows.'.replace('61', d.mods.length), body: home(d) },
  { path: 'features/', title: 'Features', about: `All ${d.mods.length} mods in Gooseify: HUDs, PvP, visuals, Hypixel stats and Bed Wars timers.`, body: features(d) },
  { path: 'compare/', title: 'Compare', about: 'Gooseify beside Lunar Client, Dawn and OneClient, with sources, and frame rates against vanilla 1.8.9.', body: compare(d) },
  { path: 'faq/', title: 'FAQ', about: 'Bans, API keys, warnings, privacy and what is open source.', body: faq(d) },
  { path: 'download/', title: 'Download', about: 'Gooseify for Apple silicon and Intel Macs and for Windows, and how to open it the first time.', body: download(d) },
  { path: '404.html', title: 'Page not found', about: 'This page does not exist.', body: missing() },
]
