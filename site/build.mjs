// Builds the website into site/dist. Needs only Node:  node site/build.mjs
// SITE_URL is where it will live, for the link previews and the page not found.
import { cpSync, existsSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { curly } from './src/html.mjs'
import { layout } from './src/layout.mjs'
import { modules } from './src/modules.mjs'
import { beta, pages } from './src/pages.mjs'

const here = (path) => new URL(path, import.meta.url)
const data = (name) => JSON.parse(readFileSync(here(`data/${name}.json`), 'utf8'))
const base = (process.env.SITE_URL || 'https://g0osey99.github.io/Gooseify/').replace(/\/*$/, '/')
const release = data('release')
// The launcher's picture shows the release's own news: the bold start of each point in its notes.
const notes = here(`../docs/releases/v${release.version}.md`)
const news = existsSync(notes) ? [...readFileSync(notes, 'utf8').matchAll(/^- \*\*(.+?)\.?\*\*/gm)].slice(0, 4).map((m) => m[1]) : []
const mods = modules()
// An address that belongs to one mod is listed once that mod is in the client.
const hosts = data('hosts').filter((h) => !h.mod || mods.some((m) => m.id === h.mod))
const faq = data('faq').map((g) => ({ ...g, items: g.items.map((i) => (release.updates && i.selfUpdating ? { ...i, a: i.selfUpdating } : i)) }))
const all = { release, news, betaTitle: beta(release.version), mods, hosts, clients: data('clients'), faq, bench: data('bench') }

rmSync(here('dist/'), { recursive: true, force: true })
cpSync(here('static/'), here('dist/'), { recursive: true })
for (const file of ['site.css', 'site.js']) cpSync(here(`src/${file}`), here(`dist/${file}`))

const list = pages(all)
for (const page of list) {
  const out = here(`dist/${page.path.endsWith('.html') ? page.path : `${page.path}index.html`}`)
  mkdirSync(new URL('.', out), { recursive: true })
  writeFileSync(out, curly(layout({ ...page, base, version: release.version })))
}
const urls = list.filter((p) => p.path !== '404.html').map((p) => `<url><loc>${base}${p.path}</loc></url>`)
writeFileSync(here('dist/sitemap.xml'), `<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">${urls.join('')}</urlset>\n`)
writeFileSync(here('dist/robots.txt'), `User-agent: *\nAllow: /\nSitemap: ${base}sitemap.xml\n`)
writeFileSync(here('dist/.nojekyll'), '')
console.log(`${list.length} pages for Gooseify ${release.version} at ${base}`)
