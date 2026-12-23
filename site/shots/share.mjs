// Makes static/img/share.png, the picture a link to the site shows, from the site's own menu and styles.
// Build the site first. Needs Google Chrome:  node site/build.mjs && node site/shots/share.mjs
import { execFileSync } from 'node:child_process'
import { rmSync, writeFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { goose } from '../src/html.mjs'
import { modules } from '../src/modules.mjs'
import { menu } from '../src/panels.mjs'

const at = (path) => fileURLToPath(new URL(path, import.meta.url))
const page = at('../dist/share.html')
writeFileSync(page, `<!doctype html><meta charset="utf-8"><link rel="stylesheet" href="site.css"><style>
body { width: 1200px; height: 630px; overflow: clip; display: grid; grid-template-columns: 470px 1fr; gap: 56px; padding-left: 64px; align-items: center; }
h1 { font-size: 62px; } p.name { display: flex; align-items: center; gap: 14px; font-size: 32px; font-weight: 600; margin-bottom: 40px; } .name .goose { color: var(--accent); }
.lead { font-size: 25px; margin-top: 24px; } .menu { width: 760px; height: 700px; align-self: start; margin-top: 64px; }
</style><div><p class="name">${goose(48)}Gooseify</p><h1>The 1.8.9 client with nothing to hide</h1><p class="lead">Free and open source, made for Bed Wars and duels.</p></div>${menu(modules(), '0.1.0')}`)
execFileSync('/Applications/Google Chrome.app/Contents/MacOS/Google Chrome', ['--headless=new', '--hide-scrollbars', '--allow-file-access-from-files', '--window-size=1200,630', `--screenshot=${at('../static/img/share.png')}`, `file://${page}`], { stdio: 'ignore' })
rmSync(page)
