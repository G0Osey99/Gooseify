import { readFileSync } from 'node:fs'

const ICONS = JSON.parse(readFileSync(new URL('icons.json', import.meta.url), 'utf8'))
const GOOSE = readFileSync(new URL('../../assets/icon/goose.svg', import.meta.url), 'utf8').replace(/^[^>]*>|<\/svg>\s*$/g, '')

export const esc = (text) => String(text).replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c])

export function icon(name, size = 16) {
  if (!ICONS[name]) throw new Error(`No icon called ${name}. Run: node site/icons.mjs`)
  return `<svg class="i" width="${size}" height="${size}" viewBox="0 0 24 24" aria-hidden="true">${ICONS[name]}</svg>`
}

export const goose = (size = 24, width = 1.75) =>
  `<svg class="i goose" width="${size}" height="${size}" viewBox="0 0 24 24" stroke-width="${width}" aria-hidden="true">${GOOSE.trim()}</svg>`

/** Curly quotes in the words of a finished page; tags, attributes and code stay as they are. */
export const curly = (html) => html.split(/(<pre[\s\S]*?<\/pre>|<script[\s\S]*?<\/script>|<[^>]+>)/).map((part) => part.startsWith('<') ? part
  : part.replace(/&quot;([^&]*)&quot;/g, '\u201c$1\u201d').replace(/"([^"]*)"/g, '\u201c$1\u201d').replace(/'/g, '\u2019')).join('')

export const each = (list, draw) => list.map(draw).join('')
