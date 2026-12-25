// Collects the Lucide icons the site uses into src/icons.json, so the site builds without installing anything.
// Run it after adding a mod with a new icon, or an icon to EXTRA:  node site/icons.mjs
import { readFileSync, writeFileSync } from 'node:fs'
import { modules } from './src/modules.mjs'

const EXTRA = `arrow-right bed chart-no-axes-column check chevron-down chevron-up circle-question-mark clapperboard download eye fast-forward flag gamepad-2 gem hand heart-pulse house layers
  layout-grid move music pause play puzzle rewind scissors search settings shield-alert shirt skip-back skip-forward step-back step-forward swords triangle-alert
  trophy user users video x`.split(/\s+/)
const from = new URL('../launcher/node_modules/@lucide/svelte/dist/icons/', import.meta.url)
const icons = {}
for (const name of [...new Set([...EXTRA, ...modules().map((m) => m.icon)])].sort()) {
  // Lucide keeps an icon's old name as a file that points at the new one.
  const file = readFileSync(new URL(`${name}.js`, from), 'utf8').match(/['"]\.\/([a-z0-9-]+\.svelte)['"]/)[1]
  const source = readFileSync(new URL(file, from), 'utf8')
  const { node } = JSON.parse(source.match(/__iconData = (\{.*\});/)[1])
  icons[name] = node.map(([tag, a]) => `<${tag} ${Object.entries(a).filter(([k]) => k !== 'key').map(([k, v]) => `${k}="${v}"`).join(' ')}/>`).join('')
}
writeFileSync(new URL('src/icons.json', import.meta.url), JSON.stringify(icons, null, 1) + '\n')
console.log(`${Object.keys(icons).length} icons`)
