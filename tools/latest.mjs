#!/usr/bin/env node
// Writes latest.json, which installed launchers read to update themselves.
//
//   node tools/latest.mjs <folder with the release files> <version> <notes file>

import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'

const [folder, version, notes] = process.argv.slice(2)
const FILES = {
  'darwin-aarch64': `Gooseify-${version}-macos-arm64.app.tar.gz`,
  'darwin-x86_64': `Gooseify-${version}-macos-x64.app.tar.gz`,
  'windows-x86_64': `Gooseify-${version}-windows-x64-setup.exe`,
}
const platforms = {}
for (const [platform, file] of Object.entries(FILES)) {
  if (!existsSync(join(folder, file))) throw new Error(`${file} is missing`)
  platforms[platform] = {
    signature: readFileSync(join(folder, `${file}.sig`), 'utf8').trim(),
    url: `https://github.com/G0Osey99/Gooseify/releases/download/v${version}/${file}`,
  }
}
const latest = { version, notes: readFileSync(notes, 'utf8').trim(), pub_date: new Date().toISOString(), platforms }
writeFileSync(join(folder, 'latest.json'), `${JSON.stringify(latest, null, 2)}\n`)
