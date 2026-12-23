#!/usr/bin/env node
// Watches a real launcher update itself, on the system it runs on.
//
//   node tools/updatetest.mjs [folder to work in]
//
// It makes a throwaway key, builds an old and a new launcher under another name, serves the new one from this
// computer, then opens the old one and waits. The first time the download has been tampered with, and the old
// launcher has to refuse it. The second time it's as it was signed, and the new launcher has to open by itself.
// An installed Gooseify and its files aren't touched.

import { execFileSync, spawn, spawnSync } from 'node:child_process'
import { cpSync, existsSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs'
import { createServer } from 'node:http'
import { arch } from 'node:os'
import { join, resolve } from 'node:path'
import { setTimeout as wait } from 'node:timers/promises'
import { fileURLToPath } from 'node:url'
import { sign, TAURI } from './signing.mjs'

const LAUNCHER = fileURLToPath(new URL('../launcher', import.meta.url))
const BUNDLES = join(LAUNCHER, 'src-tauri/target/release/bundle')
const WORK = resolve(process.argv[2] ?? join(LAUNCHER, 'src-tauri/target/updatetest'))
const NAME = 'Gooseify Update Test'
const OLD = '9.0.0', NEW = '9.0.1'
const PORT = 41789
const MAC = process.platform === 'darwin'

rmSync(WORK, { recursive: true, force: true })
mkdirSync(WORK, { recursive: true })

// --- Building ---

const key = join(WORK, 'throwaway.key')
execFileSync(process.execPath, [TAURI, 'signer', 'generate', '--ci', '-p', 'throwaway', '-w', key], { stdio: 'ignore' })
const pubkey = readFileSync(`${key}.pub`, 'utf8').trim()

const isArchive = (n) => (MAC ? n.endsWith('.app.tar.gz') : n.endsWith('-setup.exe'))
Object.assign(process.env, { TAURI_SIGNING_PRIVATE_KEY: readFileSync(key, 'utf8'), TAURI_SIGNING_PRIVATE_KEY_PASSWORD: 'throwaway' })

function build(version) {
  const config = {
    productName: NAME,
    identifier: 'dev.gooseify.updatetest',
    version,
    plugins: { updater: { pubkey, dangerousInsecureTransportProtocol: true } },
  }
  const file = join(WORK, `${version}.json`)
  writeFileSync(file, JSON.stringify(config))
  const env = {
    ...process.env,
    GOOSEIFY_UPDATE_PUBLIC_KEY: pubkey,
    GOOSEIFY_UPDATE_SOURCE: `http://127.0.0.1:${PORT}`,
  }
  const run = spawnSync(process.execPath, [TAURI, 'build', '--bundles', MAC ? 'app' : 'nsis', '--config', file], { cwd: LAUNCHER, env, encoding: 'utf8' })
  if (run.status !== 0) throw new Error(`building ${version} failed\n${run.stdout}${run.stderr}`)
  const folder = join(BUNDLES, MAC ? 'macos' : 'nsis')
  const out = join(WORK, version)
  mkdirSync(out)
  for (const name of readdirSync(folder).filter((n) => n.startsWith(NAME) && (MAC || n.includes(version)))) {
    cpSync(join(folder, name), join(out, name), { recursive: true, verbatimSymlinks: true })
  }
  // Nothing else should find a launcher with a throwaway key.
  for (const name of readdirSync(folder).filter((n) => n.startsWith(NAME))) rmSync(join(folder, name), { recursive: true, force: true })
  // Packed and signed the way the Build and Go live workflows do it.
  if (MAC) execFileSync('tar', ['-czf', join(out, `${NAME}.app.tar.gz`), '-C', out, `${NAME}.app`], { env: { ...process.env, COPYFILE_DISABLE: '1' } })
  sign(join(out, readdirSync(out).find(isArchive)), version)
  console.log(`built ${version}`)
  return out
}

// --- Serving ---

const seen = []
let archive = Buffer.alloc(0), signature = ''

const server = createServer((request, response) => {
  const path = new URL(request.url, 'http://localhost').pathname
  seen.push(path)
  const base = `http://127.0.0.1:${PORT}`
  const platform = MAC ? `darwin-${arch() === 'arm64' ? 'aarch64' : 'x86_64'}` : 'windows-x86_64'
  if (path === '/latest.json') {
    response.end(JSON.stringify({ version: NEW, notes: '- A test', platforms: { [platform]: { signature, url: `${base}/archive` } } }))
  } else if (path === '/releases.json') {
    response.end(JSON.stringify([{ assets: [{ name: 'latest.json', browser_download_url: `${base}/latest.json` }] }]))
  } else if (path === '/archive') {
    response.setHeader('content-length', archive.length)
    response.end(archive)
  } else {
    response.statusCode = 404
    response.end()
  }
})
const count = (path) => seen.filter((p) => p === path).length

// --- Installing, opening, closing ---

const home = MAC ? join(WORK, 'installed') : join(process.env.LOCALAPPDATA, NAME)
const app = join(home, `${NAME}.app`)
const program = MAC ? join(app, 'Contents/MacOS/gooseify-launcher') : join(home, 'gooseify-launcher.exe')

function installedVersion() {
  if (MAC) return execFileSync('plutil', ['-extract', 'CFBundleShortVersionString', 'raw', join(app, 'Contents/Info.plist')], { encoding: 'utf8' }).trim()
  const script = `(Get-Item -LiteralPath '${program}').VersionInfo.ProductVersion`
  return spawnSync('powershell', ['-NoProfile', '-Command', script], { encoding: 'utf8' }).stdout.trim()
}

/** Process ids of the test launcher only, by the full path of its program. */
function running() {
  if (MAC) return (spawnSync('pgrep', ['-f', program], { encoding: 'utf8' }).stdout.match(/\d+/g) ?? []).map(Number)
  const script = `Get-Process | Where-Object Path -eq '${program}' | ForEach-Object Id`
  return (spawnSync('powershell', ['-NoProfile', '-Command', script], { encoding: 'utf8' }).stdout.match(/\d+/g) ?? []).map(Number)
}

function close() {
  for (const pid of running()) {
    try {
      process.kill(pid)
    } catch {}
  }
}

function open(data) {
  mkdirSync(data, { recursive: true })
  writeFileSync(join(data, 'settings.json'), JSON.stringify({ onboarded: true, autoUpdate: true, channel: 'stable' }))
  spawn(program, [], { env: { ...process.env, GOOSEIFY_DATA: data }, detached: true, stdio: 'ignore' }).unref()
}

async function until(what, test, seconds = 60) {
  for (const end = Date.now() + seconds * 1000; Date.now() < end; await wait(500)) if (test()) return
  throw new Error(`${what} didn't happen in ${seconds} seconds. Asked for: ${seen.join(' ')}`)
}

function expect(what, truth) {
  if (!truth) throw new Error(`FAILED: ${what}. Asked for: ${seen.join(' ')}`)
  console.log(`ok: ${what}`)
}

/** The web view keeps what it was told to remember between runs, such as which update was tried. */
function forget() {
  if (!MAC) return rmSync(join(process.env.LOCALAPPDATA, 'dev.gooseify.updatetest'), { recursive: true, force: true })
  const library = join(process.env.HOME, 'Library')
  for (const part of ['WebKit', 'Caches', 'Application Support', 'HTTPStorages']) rmSync(join(library, part, 'dev.gooseify.updatetest'), { recursive: true, force: true })
}

const old = build(OLD), next = build(NEW)
const good = readFileSync(join(next, readdirSync(next).find(isArchive)))
signature = readFileSync(join(next, readdirSync(next).find((n) => n.endsWith('.sig'))), 'utf8').trim()

await new Promise((done) => server.listen(PORT, '127.0.0.1', done))
try {
  forget()
  if (MAC) cpSync(join(old, `${NAME}.app`), app, { recursive: true, verbatimSymlinks: true })
  else execFileSync(join(old, readdirSync(old).find(isArchive)), ['/S'])
  expect(`the old launcher is installed (${installedVersion()})`, installedVersion() === OLD)

  archive = Buffer.from(good)
  archive[archive.length >> 1] ^= 1
  open(join(WORK, 'data-tampered'))
  await until('the download', () => count('/archive') === 1)
  await wait(6000)
  expect('a download that was tampered with is refused', installedVersion() === OLD && running().length > 0)
  close()
  await until('closing', () => running().length === 0)

  forget()
  seen.length = 0
  archive = good
  open(join(WORK, 'data'))
  await until('the download', () => count('/archive') === 1)
  // The new launcher asks for updates as well once it's open.
  await until('the restart', () => count('/latest.json') >= 3 && running().length > 0)
  expect(`the new launcher is installed (${installedVersion()})`, installedVersion() === NEW)
  await wait(5000)
  expect('it stays open and does not update again', running().length > 0 && count('/archive') === 1)
} finally {
  close()
  server.close()
  await wait(1500)
  const uninstaller = join(home, 'uninstall.exe')
  if (!MAC && existsSync(uninstaller)) spawnSync(uninstaller, ['/S'])
  forget()
}
console.log('the update test passed')
