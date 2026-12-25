// Makes the pictures that aren't of the game: the website's link preview and goose, and everything in assets/readme.
// They're drawn from the website's own panels. Needs Google Chrome, cwebp and ffmpeg:
//   node site/shots/pictures.mjs [only the paths that have this in them]
// goose-get.webp and goose-lost.webp come straight from Blender, like the pictures in site/shots/goose.
import { join } from 'node:path'
import { film, icon, launcher, mark, menu, panels as p, pictures, ROOT } from './kit.mjs'

const only = process.argv.slice(2), wanted = (file) => !only.length || only.some((o) => file.includes(o))
const jobs = []
const add = (file, about) => { if (wanted(file)) jobs.push([join(ROOT, file), about]) }

/* The picture that says what this is: the words, our goose with its bed, and the HUDs of a game. */
const words = `<div class="at words">${mark(46)}<h1>The 1.8.9 client with nothing to hide</h1><p class="sub">Free and open source,<br>made for Bed Wars and duels</p></div>`
const css = (big) => `.words h1{letter-spacing:-.04em;line-height:1.02;font-size:${big ? 62 : 58}px;margin-top:30px}.words{left:56px;top:${big ? 92 : 84}px;width:${big ? 500 : 470}px}
.words .sub{color:var(--quiet);letter-spacing:-.01em;line-height:1.35;font-size:24px;margin-top:20px}
.right{right:36px;top:36px;bottom:36px;display:flex;flex-direction:column;justify-content:space-between;width:300px}.right .game-panel{width:300px}`
const BED = p.alertPanel('bed', 'Red bed destroyed', 'Was iced by YouAndTheGoose!', 'gold', ' data-alert="bed"')
const right = `<div class="at right" data-match>${p.sessionPanel()}<div class="at-bc">${p.alertPanel(undefined, undefined, undefined, undefined, ' data-alert="trap"')}${BED}</div>${p.gamePanel()}</div>`
// The goose and its island are drawn in Blender. These are its pictures, to go behind the words.
const GOOSE = join(ROOT, 'site/shots/goose')
export const hero = (w, h) => ({ w, h, back: join(GOOSE, 'night.webp'), css: css(w > 1250), body: words + right.replace(BED, '') })
add('site/static/img/share.png', { ...hero(1200, 630), scale: 1 })

/* The README. Its pictures bring their own graphite, so they look the same on GitHub's light and dark pages. */
const plate = (w, h, zoom, body, more = '') => ({ w, h, css: `#over{display:grid;place-items:center}#over>*{zoom:${zoom}}${more}`, body })
add('assets/readme/header.webp', hero(1280, 640))
add('assets/readme/stats.webp', plate(1280, 672, 1, p.playerList(), '.list-panel{width:1160px;font-size:22px;padding:26px 30px 24px}.list-panel td,.list-panel th{height:2.4em;padding-left:28px}'))
add('assets/readme/huds.webp', plate(1280, 560, 1.32, `<div class="huds"><div class="col">${p.playerTable()}<div class="line">${p.upgradesPanel()}${p.resourcesPanel()}</div></div><div class="col">${p.sessionPanel()}${p.gamePanel()}</div></div>`,
  '.huds{display:flex;gap:18px}.col{display:flex;flex-direction:column;justify-content:space-between;gap:14px}.line{display:flex;gap:10px;justify-content:space-between}.table-panel{width:100%}.game-panel,.session-panel{width:300px}.upgrades-panel,.resources-panel{gap:4px 12px;padding:9px 12px}'))
add('assets/readme/menu.webp', plate(900, 640, 1.02, menu(), '.menu{width:824px;height:576px}'))
add('assets/readme/launcher.webp', plate(900, 640, 1.02, launcher(), '.launcher{width:824px;height:576px}'))

const from = Date.now()
await pictures(jobs)
if (jobs.length) console.log(`${jobs.length} pictures in ${((Date.now() - from) / 1000).toFixed(0)} s`)

/* The same header, moving: twelve seconds of the game the website plays, and back to where it began. */
const moving = 'assets/readme/header-moving.webp'
if (wanted(moving)) {
  const began = Date.now()
  await film(join(ROOT, moving), {
    w: 1280, h: 640, scale: 1, quality: 82, css: `${css(true)}.at-bc{display:grid;align-self:auto}.right .at-bc{justify-self:auto}`, body: words + right,
    under: join(GOOSE, 'night.mp4'), film: `const play = match(document.querySelector('[data-match]')), SECS = 12
    const draw = (t) => {
      play(22 + t)
      document.querySelector('.right').style.opacity = Math.min(1, t / .3, (SECS - t) / .3)
    }`,
  }, { secs: 12, fps: 20 })
  console.log(`The moving header in ${((Date.now() - began) / 1000).toFixed(0)} s`)
}
// A closed Chrome's socket can keep Node waiting for minutes.
process.exit()
