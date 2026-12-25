#!/usr/bin/env node
// Makes a version the one everyone gets: the first time for a new release, or again to go back to an older one.
//
//   node tools/golive.mjs prepare <version> <folder>    fetches what's needed
//   node tools/golive.mjs sign <folder>                 the only part that needs the signing key
//   node tools/golive.mjs publish <folder>              puts it on GitHub
//
// The "Go live" workflow runs these three. Launchers read `client.json` (which files to install) and `latest.json`
// (which launcher is newest) from the first release GitHub lists that has them, and a list counts only when it's newer
// than the one they have. The Stable channel looks at GitHub's latest full version only. So a release starts out with
// its list under another name, for testing, and going back means putting the older version's list, dated now, on every
// release above it, except a beta's on a full version. The launcher itself is never moved back: that takes a new
// version. Nothing is ever deleted, because each list points at files in its own release.

import { createHash } from 'node:crypto'
import { appendFileSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { pathToFileURL } from 'node:url'
import { checkFile, sign } from './signing.mjs'

const { GITHUB_API_URL = 'https://api.github.com', GITHUB_REPOSITORY = 'G0Osey99/Gooseify' } = process.env
const RELEASES = `${GITHUB_API_URL}/repos/${GITHUB_REPOSITORY}/releases`
/** The list as it was built. It stays, so that a version can always be made the newest again. */
const BUILT = 'built-client.json'

const archives = (version) => ({
  'darwin-aarch64': `Gooseify-${version}-macos-arm64.app.tar.gz`,
  'darwin-x86_64': `Gooseify-${version}-macos-x64.app.tar.gz`,
  'windows-x86_64': `Gooseify-${version}-windows-x64-setup.exe`,
})

async function github(url, options = {}) {
  const { GH_TOKEN: token } = process.env
  const headers = { accept: 'application/vnd.github+json', ...(token && { authorization: `Bearer ${token}` }), ...options.headers }
  const reply = await fetch(url, { ...options, headers })
  if (!reply.ok) throw new Error(`GitHub answered ${reply.status} to ${options.method ?? 'GET'} ${new URL(url).pathname}`)
  return reply
}

const asset = (release, name) => release.assets.find((a) => a.name === name)
const isLive = (release) => Boolean(asset(release, 'client.json'))

const isBeta = (version) => version.includes('-')

const { compare } = new Intl.Collator('en', { numeric: true })
/** Whether version `a` comes before `b`: beta.9 before beta.10, and 1.0.0-beta.10 before 1.0.0. */
const before = (a, b) => compare(...[a, b].map((v) => (isBeta(v) ? v : `${v}-z`))) < 0

async function prepare(version, folder) {
  mkdirSync(folder, { recursive: true })
  const tag = `v${version}`
  const releases = (await (await github(`${RELEASES}?per_page=50`)).json()).filter((r) => !r.draft)
  const release = releases.find((r) => r.tag_name === tag)
  if (!release) throw new Error(`There is no release ${tag}. There are: ${releases.map((r) => r.tag_name).join(', ')}`)

  const download = async (from, name) => {
    const found = asset(from, name)
    if (!found) throw new Error(`${from.tag_name} has no ${name}`)
    return Buffer.from(await (await github(found.url, { headers: { accept: 'application/octet-stream' } })).arrayBuffer())
  }
  const mod = (list) => list.mods.find((m) => m.id === 'gooseify')
  const list = JSON.parse(await download(release, asset(release, BUILT) ? BUILT : 'client.json'))
  const ours = mod(list)
  if (ours.version !== version) throw new Error(`The list in ${tag} is for ${ours.version}`)
  // The files that players get from the release itself: our mod, and what we carry a copy of.
  const carried = (list.loader?.libraries ?? []).filter((l) => l.mirror)
  for (const [url, kind, hash] of [[ours.url, 'sha512', ours.sha512], ...carried.map((l) => [l.url, 'sha1', l.sha1])]) {
    const data = Buffer.from(await (await fetch(url)).arrayBuffer())
    if (createHash(kind).update(data).digest('hex') !== hash) throw new Error(`${url} isn't the file in the list`)
  }
  writeFileSync(join(folder, 'client.json'), `${JSON.stringify({ ...list, sequence: Math.floor(Date.now() / 1000) }, null, 2)}\n`)
  writeFileSync(join(folder, 'notes.md'), release.body ?? '')

  // GitHub's order isn't always newest first: from the same day, beta.10 comes below beta.9. So a new version's list
  // also goes on the releases above it, unless they offer a newer one. Going back replaces those too. The version's own
  // release comes last, so that a run that fails halfway can be started again.
  // A full version's release never gets a beta's list, as the Stable channel looks at nothing else.
  const above = releases.slice(0, releases.indexOf(release)).filter(isLive)
  const targets = []
  for (const other of above) {
    if (isBeta(version) && !isBeta(other.tag_name)) continue
    const offered = mod(JSON.parse(await download(other, 'client.json'))).version
    if (isLive(release) || !before(version, offered)) targets.push(other)
  }
  // The Beta channel gets whatever is listed first.
  if (isBeta(version) && above.length > 0 && !isBeta(above[0].tag_name)) {
    console.log(`::warning title=Go live::The Beta channel stays on ${above[0].tag_name}, which GitHub lists above ${tag}. A new beta would come above it`)
  }
  targets.push(release)

  // Beta 6 and older don't have all three, as they can't update themselves.
  const missing = Object.values(archives(version)).filter((name) => !asset(release, name))
  const files = missing.length > 0 ? [] : Object.values(archives(version))
  const unsigned = files.filter((name) => !asset(release, `${name}.sig`))
  for (const name of files) {
    if (unsigned.includes(name)) writeFileSync(join(folder, name), await download(release, name))
    else writeFileSync(join(folder, `${name}.sig`), await download(release, `${name}.sig`))
  }
  const plan = {
    version,
    first: !isLive(release),
    updates: files.length > 0,
    unsigned,
    release: release.id,
    targets: targets.map((r) => ({ id: r.id, tag: r.tag_name })),
  }
  if (plan.first && !plan.updates) throw new Error(`${tag} has no ${missing.join(' or ')}, which launchers update from`)
  writeFileSync(join(folder, 'plan.json'), `${JSON.stringify(plan, null, 2)}\n`)
  if (process.env.GITHUB_OUTPUT) appendFileSync(process.env.GITHUB_OUTPUT, `first=${plan.first}\n`)
  console.log(`${version} goes on ${plan.targets.map((t) => t.tag).join(', ')}`)
}

function signAll(folder) {
  const { GOOSEIFY_UPDATE_PUBLIC_KEY: publicKey, TAURI_SIGNING_PRIVATE_KEY: key } = process.env
  if (!key || !publicKey) throw new Error('TAURI_SIGNING_PRIVATE_KEY or GOOSEIFY_UPDATE_PUBLIC_KEY is missing. docs/RELEASING.md says how to set them')
  const { version, updates, unsigned } = JSON.parse(readFileSync(join(folder, 'plan.json'), 'utf8'))
  for (const name of unsigned) {
    sign(join(folder, name), version)
    checkFile(join(folder, name), publicKey, version)
  }
  sign(join(folder, 'client.json'))
  checkFile(join(folder, 'client.json'), publicKey)
  // One without updates is named all the same, with no files: a launcher only takes a newer version, so it stays as it
  // is instead of being offered the one that's being taken back.
  const platforms = Object.entries(updates ? archives(version) : {}).map(([platform, name]) => [platform, {
    signature: readFileSync(join(folder, `${name}.sig`), 'utf8').trim(),
    url: `https://github.com/${GITHUB_REPOSITORY}/releases/download/v${version}/${name}`,
  }])
  const latest = { version, notes: readFileSync(join(folder, 'notes.md'), 'utf8').trim(), pub_date: new Date().toISOString(), platforms: Object.fromEntries(platforms) }
  writeFileSync(join(folder, 'latest.json'), `${JSON.stringify(latest, null, 2)}\n`)
  console.log('Signed')
}

async function publish(folder) {
  const { version, first, unsigned, release, targets } = JSON.parse(readFileSync(join(folder, 'plan.json'), 'utf8'))

  /** Uploads under another name first, so that a failed upload leaves the old file where it was. */
  async function put(target, name, data) {
    const url = target.upload_url.replace(/\{.*$/, '')
    const leftover = asset(target, `new-${name}`)
    if (leftover) await github(leftover.url, { method: 'DELETE' })
    const made = await (await github(`${url}?name=new-${name}`, { method: 'POST', body: data, headers: { 'content-type': 'application/octet-stream' } })).json()
    const old = asset(target, name)
    if (old) await github(old.url, { method: 'DELETE' })
    await github(made.url, { method: 'PATCH', body: JSON.stringify({ name }) })
  }

  for (const { id, tag } of targets) {
    const target = await (await github(`${RELEASES}/${id}`)).json()
    if (id === release) for (const name of unsigned) await put(target, `${name}.sig`, readFileSync(join(folder, `${name}.sig`)))
    // Releases before this tool have only the one list, which is about to be replaced.
    const list = asset(target, 'client.json')
    if (list && !asset(target, BUILT)) {
      const built = await github(list.url, { headers: { accept: 'application/octet-stream' } })
      await put(target, BUILT, Buffer.from(await built.arrayBuffer()))
    }
    // The list comes last: it's what makes a release count.
    for (const name of ['latest.json', 'client.json.sig', 'client.json']) {
      await put(target, name, readFileSync(join(folder, name)))
    }
    console.log(`${tag} now gives players ${version}`)
  }
  if (first) {
    const stable = !isBeta(version)
    const body = { name: `Gooseify v${version}`, prerelease: !stable, make_latest: String(stable) }
    await github(`${RELEASES}/${release}`, { method: 'PATCH', body: JSON.stringify(body) })
  }
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) {
  const [step, ...rest] = process.argv.slice(2)
  const run = { prepare, sign: signAll, publish }[step]
  if (!run || rest.length !== (step === 'prepare' ? 2 : 1)) {
    console.error('usage: node tools/golive.mjs prepare <version> <folder> | sign <folder> | publish <folder>')
    process.exit(1)
  }
  await run(...rest)
}
