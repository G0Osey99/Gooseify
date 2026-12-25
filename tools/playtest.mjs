#!/usr/bin/env node
// Plays a script in the real game, installed by the launcher with every speed mod, and fails on trouble.
//
//   cd mod && ./gradlew remapJar remapDevJar && cd ..
//   node tools/playtest.mjs [script] [folder for pictures] [seconds]
//
// It installs into launcher/src-tauri/target/playtest, never the real game folder. Extra Java options can be
// given in PLAYTEST_JVM.

import { spawnSync } from 'node:child_process'
import { cpSync, existsSync, mkdirSync, readdirSync, readFileSync, writeFileSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const ROOT = fileURLToPath(new URL('..', import.meta.url))
const RUST = join(ROOT, 'launcher/src-tauri')
const DATA = process.env.GOOSEIFY_DATA ?? join(RUST, 'target/playtest')
const script = resolve(process.argv[2] ?? join(ROOT, 'mod/src/dev/scripts/smoke.txt'))
const shots = resolve(process.argv[3] ?? join(DATA, 'shots'))
const seconds = Number(process.argv[4] ?? 90)

function jar(folder) {
  const name = existsSync(folder) && readdirSync(folder).find((f) => f.endsWith('.jar'))
  if (!name) throw new Error(`no jar in ${folder}: run ./gradlew remapJar remapDevJar in mod first`)
  return join(folder, name)
}

const env = { ...process.env, GOOSEIFY_DATA: DATA, GOOSEIFY_DEV_OFFLINE: process.env.GOOSEIFY_DEV_OFFLINE ?? 'Goose,Duck,Swan', GOOSEIFY_MOD_JAR: jar(join(ROOT, 'mod/build/libs')) }
function cargo(args, more) {
  const run = spawnSync('cargo', args, { cwd: RUST, env: { ...env, ...more }, encoding: 'utf8', maxBuffer: 1 << 28 })
  if (run.error) throw run.error
  return run
}
const launcher = (args, more) => cargo(['run', '-q', '--example', 'play', '--', ...args], more)

mkdirSync(shots, { recursive: true })
mkdirSync(join(DATA, 'game/mods'), { recursive: true })
cpSync(jar(join(ROOT, 'mod/build/harness')), join(DATA, 'game/mods/gooseify-harness.jar'))
const jvmArgs = [`-Dgooseify.script=${script}`, `-Dgooseify.shots=${shots}`, `-Dgooseify.timeout=${seconds}`, process.env.PLAYTEST_JVM]
writeFileSync(join(DATA, 'settings.json'), JSON.stringify({ jvmArgs: jvmArgs.filter(Boolean).map((a) => a.replaceAll('\\', '/')).join(' '), onboarded: true }))
// Dynamic FPS slows an unwatched window down, which is what this is.
if (!existsSync(join(DATA, 'mods.json'))) writeFileSync(join(DATA, 'mods.json'), JSON.stringify({ overrides: { dynamic_fps: false }, managed: [] }))

if (process.env.PLAYTEST_INSTALLED !== '1') {
  const built = cargo(['build', '-q', '--example', 'play'])
  if (built.status !== 0) throw new Error(built.stderr)
  // A new Windows computer has few of the certificates our sites need, so the launcher has to do with its own.
  const none = join(DATA, 'no-certificates.pem')
  writeFileSync(none, '')
  const installed = launcher(['--install'], { SSL_CERT_FILE: none })
  // Playing would install what's missing with the computer's certificates, and hide it.
  if (installed.status !== 0) throw new Error(`the install failed\n${installed.stdout}${installed.stderr}`)
  console.log(installed.stdout.trim().split('\n').at(-1))
}
if (process.argv.includes('--install')) process.exit(0)

const played = launcher(['--keep', String(seconds)])
const output = played.stdout + played.stderr
writeFileSync(join(shots, 'game.log'), output)
const lines = output.split('\n')
for (const line of lines.filter((l) => l.includes('[harness]'))) console.log(line)

const trouble = /failed injection check|InvalidInjection|InvalidMixin|MixinTransformerError|MixinApplyError|SHOT FAILED|CHECK FAILED|\[harness\] TIMEOUT|Reported exception|at dev\.gooseify\./
const bad = lines.filter((l) => trouble.test(l))
for (const line of bad.slice(0, 40)) console.error(line)
if (bad.length || !output.includes('[harness] DONE')) {
  if (!bad.length) console.error(lines.slice(-60).join('\n'))
  console.error(`the playtest failed; the whole log is ${join(shots, 'game.log')}`)
  process.exit(1)
}
console.log(`the playtest passed; pictures are in ${shots}`)
