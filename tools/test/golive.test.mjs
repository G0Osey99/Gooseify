// Puts versions out and takes them back on a stand-in for GitHub, with a throwaway key.  node --test tools/test/golive.test.mjs

import assert from 'node:assert/strict'
import { execFile, execFileSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { mkdtempSync, readFileSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { after, test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { promisify } from 'node:util'
import { check, TAURI } from '../signing.mjs'
import { fakeGithub } from './github.mjs'

const TOOL = fileURLToPath(new URL('../golive.mjs', import.meta.url))
const SITE = fileURLToPath(new URL('../../site/release.mjs', import.meta.url))
const work = mkdtempSync(join(tmpdir(), 'golive-'))
const github = await fakeGithub()
after(() => {
  github.close()
  rmSync(work, { recursive: true, force: true })
})

function makeKey(name) {
  const file = join(work, name)
  execFileSync(process.execPath, [TAURI, 'signer', 'generate', '--ci', '-p', 'throwaway', '-w', file], { stdio: 'ignore' })
  return { publicKey: readFileSync(`${file}.pub`, 'utf8'), secret: readFileSync(file, 'utf8') }
}
const key = makeKey('right.key'), other = makeKey('wrong.key')

/** Each step gets only what the workflow gives it. */
async function goLive(version, { secret = key.secret } = {}) {
  const folder = mkdtempSync(join(work, 'run-'))
  const step = (args, env) => promisify(execFile)(process.execPath, [TOOL, ...args], { env: { PATH: process.env.PATH, GITHUB_API_URL: github.base, ...env } })
  const { stdout } = await step(['prepare', version, folder], { GH_TOKEN: 't' })
  await step(['sign', folder], { TAURI_SIGNING_PRIVATE_KEY: secret, TAURI_SIGNING_PRIVATE_KEY_PASSWORD: 'throwaway', GOOSEIFY_UPDATE_PUBLIC_KEY: key.publicKey })
  await step(['publish', folder], { GH_TOKEN: 't' })
  return stdout
}

/** What the Build workflow leaves on a release. */
function build(version, { legacy = false } = {}) {
  const jar = `the jar of ${version}`
  const carried = `a library in ${version}`
  const libraries = [{ url: `${github.base}/download/v${version}/library.jar`, mirror: 'https://a.site/library.jar', sha1: createHash('sha1').update(carried).digest('hex') }]
  const list = JSON.stringify({ sequence: 5, loader: legacy ? {} : { libraries }, mods: [{ id: 'gooseify', version, url: `${github.base}/download/v${version}/gooseify-${version}.jar`, sha512: createHash('sha512').update(jar).digest('hex') }] })
  const updates = ['macos-arm64.app.tar.gz', 'macos-x64.app.tar.gz', 'windows-x64-setup.exe'].map((end) => [`Gooseify-${version}-${end}`, `${end} ${version}`])
  return github.add(`v${version}`, {
    [`gooseify-${version}.jar`]: jar,
    ...(legacy ? {} : { 'library.jar': carried }),
    [legacy ? 'client.json' : 'built-client.json']: list,
    ...(legacy ? {} : Object.fromEntries(updates)),
  })
}

/** What a launcher finds on a release, checked the way it checks. */
function served(release) {
  const file = (name) => release.assets.find((a) => a.name === name)?.data
  const list = file('client.json')
  check('client.json', list, String(file('client.json.sig')), key.publicKey)
  const latest = JSON.parse(file('latest.json'))
  for (const { url, signature } of Object.values(latest.platforms)) {
    const [, tag, name] = url.match(/\/download\/([^/]+)\/(.+)$/)
    const { data } = github.releases.find((r) => r.tag_name === tag).assets.find((a) => a.name === name)
    check(name, data, signature, key.publicKey, latest.version)
  }
  const { sequence, mods } = JSON.parse(list)
  return { sequence, list: mods[0].version, launcher: latest.version, offers: Object.keys(latest.platforms).length }
}
const newest = () => served(github.releases.find((r) => r.assets.some((a) => a.name === 'client.json')))
const names = (release) => release.assets.map((a) => a.name).sort()

test('a release reaches players only when it goes live, and can be taken back', async () => {
  const old = build('1.0.0-beta.1', { legacy: true })
  const two = build('1.0.0-beta.2')
  assert.ok(!names(two).includes('client.json'))

  // Without the right key nothing changes.
  const before = names(two)
  await assert.rejects(goLive('1.0.0-beta.2', { secret: '' }), /TAURI_SIGNING_PRIVATE_KEY/)
  await assert.rejects(goLive('1.0.0-beta.2', { secret: other.secret }), /another key/)
  await assert.rejects(goLive('1.0.0-beta.9'), /no release v1\.0\.0-beta\.9/)
  // Nor without the files its list points at.
  const library = two.assets.find((a) => a.name === 'library.jar')
  const { data } = library
  library.data = Buffer.from('something else')
  await assert.rejects(goLive('1.0.0-beta.2'), /library\.jar isn't the file in the list/)
  library.data = data
  assert.deepEqual(names(two), before)

  await goLive('1.0.0-beta.2')
  const first = newest()
  assert.deepEqual([first.list, first.launcher, first.offers], ['1.0.0-beta.2', '1.0.0-beta.2', 3])
  assert.ok(first.sequence > 1e9)
  assert.deepEqual([two.name, two.prerelease], ['Gooseify v1.0.0-beta.2', true])

  const three = build('1.0.0-beta.3')
  assert.equal(newest().list, '1.0.0-beta.2')
  await new Promise((done) => setTimeout(done, 1000)) // the date in a list has whole seconds
  await goLive('1.0.0-beta.3')
  assert.equal(newest().list, '1.0.0-beta.3')

  // Back to 2, on the newest release, with a newer date than the list everyone has.
  const bad = served(three).sequence
  await new Promise((done) => setTimeout(done, 1000))
  await goLive('1.0.0-beta.2')
  assert.deepEqual([served(three).list, served(three).launcher], ['1.0.0-beta.2', '1.0.0-beta.2'])
  assert.ok(served(three).sequence > bad)
  assert.equal(served(two).list, '1.0.0-beta.2')

  // The oldest kind has one list and no updates. Its own list and the others' are kept, and nobody is offered the
  // launchers that came after it.
  await goLive('1.0.0-beta.1')
  for (const release of [three, two, old]) {
    assert.deepEqual([served(release).list, served(release).launcher, served(release).offers], ['1.0.0-beta.1', '1.0.0-beta.1', 0])
  }
  assert.ok(names(old).includes('built-client.json'))

  // And forward again.
  await goLive('1.0.0-beta.3')
  assert.deepEqual([newest().list, newest().launcher], ['1.0.0-beta.3', '1.0.0-beta.3'])
  for (const release of github.releases) assert.ok(names(release).every((name) => !name.startsWith('new-')))
})

test('a stable version becomes the latest release and leaves a newer beta alone', async () => {
  const stable = build('1.0.0')
  const beta = build('1.1.0-beta.1')
  await goLive('1.1.0-beta.1')
  await goLive('1.0.0')
  assert.deepEqual([stable.prerelease, stable.make_latest, served(stable).list], [false, 'true', '1.0.0'])
  assert.deepEqual([beta.prerelease, served(beta).list], [true, '1.1.0-beta.1'])
})

test('the website offers the stable version, and a beta only while there is no other', async () => {
  const github = await fakeGithub()
  try {
    const release = (version, { live = version, stable = false } = {}) => Object.assign(github.add(`v${version}`, {
      ...Object.fromEntries(['macos-arm64.dmg', 'macos-x64.dmg', 'windows-x64-setup.exe'].map((end) => [`Gooseify-${version}-${end}`, version])),
      ...(live && { 'latest.json': JSON.stringify({ version: live, platforms: { a: {} } }) }),
    }), stable && { prerelease: false, make_latest: 'true' })
    const offered = async () => {
      const file = join(work, 'release.json')
      await promisify(execFile)(process.execPath, [SITE, file], { env: { PATH: process.env.PATH, GITHUB_API_URL: github.base } })
      return JSON.parse(readFileSync(file, 'utf8')).version
    }
    release('1.0.0-beta.9')
    release('1.0.0-beta.10')
    release('1.0.0-beta.11', { live: null })
    assert.equal(await offered(), '1.0.0-beta.10')
    const first = release('1.0.0', { stable: true })
    for (let n = 1; n <= 11; n++) release(`1.1.0-beta.${n}`)
    assert.equal(await offered(), '1.0.0')
    // A bad stable version that was taken back names the one before it.
    first.make_latest = 'false'
    release('1.0.1', { live: '1.0.0', stable: true })
    assert.equal(await offered(), '1.0.0')
  } finally {
    github.close()
  }
})

test('a release reaches players on the first run when GitHub lists it below older ones', async () => {
  const day = [7, 8, 9].map((n) => build(`2.0.0-beta.${n}`))
  for (const n of [7, 8]) await goLive(`2.0.0-beta.${n}`)
  const ten = build('2.0.0-beta.10')
  const next = build('2.1.0-beta.1')
  await goLive('2.1.0-beta.1')
  // As GitHub had them on the day beta 10 came out. 9 is still being tested, and 2.1 is newer.
  github.releases.splice(0, 5, next, day[1], day[0], day[2], ten)

  await goLive('2.0.0-beta.10')
  for (const release of [day[1], day[0], ten]) assert.deepEqual([served(release).list, served(release).launcher], ['2.0.0-beta.10', '2.0.0-beta.10'])
  assert.ok(!names(day[2]).includes('client.json'))
  assert.equal(served(next).list, '2.1.0-beta.1')

  // What counts is the version a release offers: 7 and 8 have the list of 10 now, which 9 must not replace.
  await goLive('2.0.0-beta.9')
  for (const release of [day[1], day[0], ten]) assert.equal(served(release).list, '2.0.0-beta.10')

  // The stable version is newer than its betas, wherever they are.
  const stable = build('2.0.0')
  github.releases.splice(0, 6, day[1], day[0], ten, stable)
  await goLive('2.0.0')
  assert.equal(newest().list, '2.0.0')
})

test('a beta never goes to the players of a full version', async () => {
  const lists = (...releases) => releases.map((r) => served(r).list)
  const one = build('3.1.0-beta.1')
  await goLive('3.1.0-beta.1')
  const full = build('3.0.1')
  await goLive('3.0.1')
  const two = build('3.1.0-beta.2')
  await goLive('3.1.0-beta.2')
  assert.deepEqual(lists(two, full, one), ['3.1.0-beta.2', '3.0.1', '3.1.0-beta.1'])

  // Going back to the first beta, from above the full version that came out in between.
  assert.doesNotMatch(await goLive('3.1.0-beta.1'), /warning/)
  assert.deepEqual(lists(two, full, one), ['3.1.0-beta.1', '3.0.1', '3.1.0-beta.1'])

  // A new one that GitHub lists below it.
  const three = build('3.1.0-beta.3')
  github.releases.splice(0, 4, full, three, two, one)
  assert.match(await goLive('3.1.0-beta.3'), /::warning.*stays on v3\.0\.1/)
  assert.deepEqual(lists(full, three), ['3.0.1', '3.1.0-beta.3'])
})
