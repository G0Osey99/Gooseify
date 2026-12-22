#!/usr/bin/env node
// Puts one version number everywhere it is written:  node tools/version.mjs 0.1.0-beta.1
import { readFile, writeFile } from 'node:fs/promises'

const version = process.argv[2]
if (!/^\d+\.\d+\.\d+(-[a-z]+\.\d+)?$/.test(version ?? '')) {
  console.error('usage: node tools/version.mjs 0.1.0  (or 0.1.0-beta.1)')
  process.exit(1)
}

const PLACES = [
  ['mod/gradle.properties', /^(mod_version=).*$/m],
  ['launcher/package.json', /^( {2}"version": ").*(",)$/m],
  ['launcher/package-lock.json', /^( {2}"version": ").*(",)$/m],
  ['launcher/package-lock.json', /("packages": \{\n {4}"": \{\n(?: {6}.*\n)*? {6}"version": ").*(",)/],
  ['launcher/src-tauri/tauri.conf.json', /^( {2}"version": ").*(",)$/m],
  ['launcher/src-tauri/Cargo.toml', /^(version = ").*(")$/m],
  ['launcher/src-tauri/Cargo.lock', /(name = "gooseify-launcher"\nversion = ").*(")/],
]
for (const [path, pattern] of PLACES) {
  const file = new URL(`../${path}`, import.meta.url)
  const text = await readFile(file, 'utf8')
  if (!pattern.test(text)) throw new Error(`${path} has no version where expected`)
  await writeFile(file, text.replace(pattern, (_, before, after) => `${before}${version}${typeof after === 'string' ? after : ''}`))
}
console.log(`version ${version}`)
