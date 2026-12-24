#!/usr/bin/env node
// Writes launcher/src-tauri/THIRD-PARTY.txt: the licence of everything inside the launcher that others made. Most of
// them ask for that in every copy, so it's bundled with the app. Run it after changing a dependency:
//
//   cd launcher && npm ci && cd .. && node tools/licences.mjs [--check]
//
// --check writes nothing and fails if the file is out of date.

import { execFileSync } from 'node:child_process'
import { readdirSync, readFileSync, writeFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const ROOT = fileURLToPath(new URL('..', import.meta.url))
const OUT = join(ROOT, 'launcher/src-tauri/THIRD-PARTY.txt')
const TARGETS = ['aarch64-apple-darwin', 'x86_64-apple-darwin', 'x86_64-pc-windows-msvc']
/** What ends up in the built page. The other npm packages only build it. */
const NPM = ['@lucide/svelte', '@tauri-apps/api', '@tauri-apps/plugin-dialog', 'svelte']
/** Some crates only name their licence. These come with the text of the same one. */
const SAME_TEXT = { 'MPL-2.0': 'cssparser', 'BSD-3-Clause': 'alloc-no-stdlib' }

const read = (file) => readFileSync(file, 'utf8').replaceAll('\r\n', '\n').trim()
const byName = (a, b) => (a < b ? -1 : a > b ? 1 : 0)

/** Every crate that is compiled into the launcher, on any system. Macros and build scripts only run while it's built. */
function crates() {
  const args = ['metadata', '--format-version', '1', '--locked', ...TARGETS.flatMap((t) => ['--filter-platform', t])]
  const { packages, resolve } = JSON.parse(execFileSync('cargo', args, { cwd: join(ROOT, 'launcher/src-tauri'), encoding: 'utf8', maxBuffer: 1 << 28 }))
  const known = new Map(packages.map((p) => [p.id, p])), nodes = new Map(resolve.nodes.map((n) => [n.id, n]))
  const seen = new Set(), next = [resolve.root]
  while (next.length) {
    const id = next.pop()
    if (seen.has(id)) continue
    seen.add(id)
    for (const { pkg, dep_kinds: kinds } of nodes.get(id).deps) {
      const macro = known.get(pkg).targets.some((t) => t.kind.includes('proc-macro'))
      if (!macro && kinds.some((k) => k.kind === null)) next.push(pkg)
    }
  }
  seen.delete(resolve.root)
  return [...seen].map((id) => known.get(id)).map((p) => ({ name: p.name, version: p.version, licence: p.license, url: p.repository, authors: p.authors, folder: dirname(p.manifest_path) }))
}

const packages = () => NPM.map((name) => {
  const folder = join(ROOT, 'launcher/node_modules', name)
  const { version, license, repository } = JSON.parse(read(join(folder, 'package.json')))
  const url = (repository?.url ?? repository ?? '').replace(/^git\+/, '').replace(/\.git$/, '')
  return { name, version, licence: license, url, authors: [], folder }
})

/** The texts that come with it. With a choice of licences, that's the MIT one if it has a file of its own. */
function texts({ licence, folder }) {
  const files = readdirSync(folder, { withFileTypes: true }).filter((f) => f.isFile() && !f.name.endsWith('.spdx')).map((f) => f.name).sort(byName)
  const all = files.filter((f) => /^(licen[sc]e|copying|copyright|unlicen[sc]e|notice)/i.test(f))
  const mit = / OR |\//.test(licence) && !licence.includes(' AND ') ? all.filter((f) => /mit/i.test(f)) : []
  return (mit.length ? mit : all).map((f) => read(join(folder, f)))
}

const mit = (who) => read(join(ROOT, 'LICENSE')).replace(/^Copyright .*$/m, `Copyright (c) ${who}`)

function withoutText(each, everyone) {
  if (/\bMIT\b/.test(each.licence)) return mit(each.authors.length ? each.authors.join(', ') : `the authors of ${each.name}`)
  const same = everyone.find((e) => e.name === SAME_TEXT[each.licence])
  if (!same) throw new Error(`${each.name} has no licence file. Find the text of ${each.licence} and add it to SAME_TEXT`)
  return texts(same).join('\n\n')
}

const everyone = [...packages(), ...crates()].sort((a, b) => byName(a.name, b.name) || byName(a.version, b.version))
const uses = new Map([[read(join(ROOT, 'assets/fonts/Inter-LICENSE.txt')), ['Inter, the font (https://github.com/rsms/inter)']]])
for (const each of everyone) {
  const found = texts(each)
  for (const text of found.length ? found : [withoutText(each, everyone)]) {
    uses.set(text, [...(uses.get(text) ?? []), `${each.name} ${each.version}, ${each.licence}${each.url ? ` (${each.url})` : ''}`])
  }
}

const line = '='.repeat(80)
const text = `The Gooseify launcher is made with the work of others. Here is what it contains, with the licence of each.
The game's own mods bring theirs in their files, and the launcher lists them under Settings, About.

${[...uses].map(([licence, names]) => `${line}\n${names.join('\n')}\n${line}\n\n${licence}\n`).join('\n')}`

if (process.argv.includes('--check')) {
  if (read(OUT) !== text.trim()) {
    console.error('launcher/src-tauri/THIRD-PARTY.txt is out of date: run node tools/licences.mjs')
    process.exit(1)
  }
  console.log(`The licences of ${everyone.length} packages are up to date`)
} else {
  writeFileSync(OUT, text)
  console.log(`Wrote ${uses.size} licences of ${everyone.length} packages`)
}
