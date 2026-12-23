#!/usr/bin/env node
// Regenerates channel/client.json: every file the launcher installs, pinned by hash.
//
//   node tools/channel.mjs
//   node tools/channel.mjs --only-gooseify --gooseify path/to/gooseify.jar --gooseify-version 0.1.0
//
// The second form is what a release does: everything else stays pinned as it was committed.
//
// Mods are downloaded here only to check their hashes; nothing is stored or redistributed. The one file each release does
// carry a copy of is CARRIED, which goes in channel/files.

import { createHash } from 'node:crypto'
import { mkdir, readFile, writeFile, rename } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'

const OUT = fileURLToPath(new URL('../channel/client.json', import.meta.url))
const FILES = fileURLToPath(new URL('../channel/files', import.meta.url))
const AGENT = 'gooseify-channel-tool'
const MINECRAFT = '1.8.9'
const LOADER = '0.20.1'
const REPO = 'G0Osey99/Gooseify'
const ALL = ['macos-arm64', 'macos-x64', 'windows-x64']
const MAC = ['macos-arm64', 'macos-x64']

// Libraries taken from Maven Central in place of the version Ornithe lists. Its log4j 2.19.0 has known flaws
// (CVE-2025-68161, CVE-2026-34477, CVE-2026-34479, CVE-2026-34480 and CVE-2026-49844), all fixed by 2.25.5.
const CENTRAL = 'https://repo1.maven.org/maven2/'
const NEWER = [
  'org.apache.logging.log4j:log4j-api:2.25.6',
  'org.apache.logging.log4j:log4j-core:2.25.6',
  'org.apache.logging.log4j:log4j-slf4j2-impl:2.25.6',
]

// Ornithe lists this one for the log4j that Minecraft came with. Ours is newer and our log format is our own, and its
// other classes, Mojang's list of blocked servers, are in Mojang's netty as well. It's not ours to carry, either.
const UNUSED = 'net.ornithemc:log4j-patch'

// Every install needs this, and only Ornithe's small site has it. Its licence is CC0, so each release carries a copy,
// and the site is the second address.
const CARRIED = 'net.ornithemc:calamus-intermediary-gen2'

// The whole choice of mods. `licence` is what was reviewed: a change stops the run.
// Our video settings show those of Argentum, Extras, Cera and Sarcio: docs/MOD.md says what to check when one updates.
const MODS = [
  { project: 'wx17t6U9', version: 'lerMc8P6', id: 'pylon', kind: 'library', required: true, licence: 'LGPL-3.0-only' },
  { project: 'EHGtwpJv', version: 'hZiJswqZ', id: 'osl', kind: 'library', required: true, licence: 'Apache-2.0' },
  { project: 'QRMV06RW', version: 'Cwu0SPxm', id: 'argentum', kind: 'performance', licence: 'LicenseRef-All-Rights-Reserved' },
  { project: 'Tc8Lbsu7', version: 'KJeG66Gp', id: 'argentum-extras', kind: 'performance', licence: 'LicenseRef-All-Rights-Reserved' },
  { project: 'z4ctq7MO', version: 'z9XqHPX4', id: 'cera', kind: 'performance', licence: 'LicenseRef-All-Rights-Reserved' },
  { project: 'VIiRf1ei', version: 'hYWAFIpP', id: 'sarcio', kind: 'performance', licence: 'LGPL-3.0-or-later' },
  { project: 'zvNzKfGF', version: 'LQj9vOzN', id: 'asynclogger', kind: 'performance', licence: 'LGPL-3.0-only' },
  { project: 'mL0gJygK', version: 'tJQcfbYI', id: 'exploint', kind: 'performance', licence: 'LGPL-3.0-only' },
  { project: 'rCItxJku', version: 'DpiAzkoT', id: 'dynamic_fps', kind: 'performance', licence: 'MIT' },
  { project: 'XDGYMuZ6', version: 'LvjrLQ4H', id: 'slipstream', kind: 'performance', licence: 'MIT', platforms: MAC },
  // GLA replaces Apple's OpenGL. Argentum runs without it, so it's offered but starts off.
  { project: 'I8Eiesvj', version: 'tCtad8jZ', id: 'gla', kind: 'performance', licence: 'LicenseRef-All-Rights-Reserved', platforms: ['macos-arm64'], off: true },
  { project: '7ZoK90Xo', version: 'ZKOItDNB', id: 'windows-priority-boost', kind: 'performance', licence: 'MIT', platforms: ['windows-x64'] },
]

// Settings written once, when the file doesn't exist yet.
const SEEDS = [
  // No frame cap: the game's own defaults are 120 and vertical sync on.
  { path: 'options.txt', text: 'maxFps:260\nenableVsync:false\n' },
  // Cera would otherwise ask optifine.net for the cape of every player it sees.
  { path: 'config/cera.json', text: '{\n  "optifine_cosmetics": false\n}\n' },
]

async function get(url) {
  for (let attempt = 1; ; attempt++) {
    const res = await fetch(url, { headers: { 'user-agent': AGENT } }).catch((error) => ({ ok: false, status: String(error) }))
    if (res.ok) return res
    if (attempt === 3) throw new Error(`${url}: ${res.status}`)
    await new Promise((done) => setTimeout(done, attempt * 1000))
  }
}
const json = async (url) => (await get(url)).json()
const bytes = async (url) => Buffer.from(await (await get(url)).arrayBuffer())
const digest = (algorithm, data) => createHash(algorithm).update(data).digest('hex')

async function minecraft() {
  const index = await json('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json')
  const entry = index.versions.find((v) => v.id === MINECRAFT)
  const data = await bytes(entry.url)
  if (digest('sha1', data) !== entry.sha1) throw new Error('the version file does not match its hash')
  return { version: MINECRAFT, url: entry.url, sha1: entry.sha1, size: data.length }
}

function mavenPath(name) {
  const [group, artifact, version] = name.split(':')
  return `${group.replaceAll('.', '/')}/${artifact}/${version}/${artifact}-${version}.jar`
}

async function library({ name, url, sha1 }) {
  const address = url + mavenPath(name)
  const data = await bytes(address)
  const actual = digest('sha1', data)
  if (sha1 && sha1 !== actual) throw new Error(`${name} does not match the profile's hash`)
  return { name, path: mavenPath(name), url: address, sha1: actual, size: data.length }
}

const artifact = (name) => name.split(':').slice(0, 2).join(':')

/** `listed`, or the newer version of it when there is one. Central publishes each file's hash beside it. */
async function newest(listed) {
  const name = NEWER.find((n) => artifact(n) === artifact(listed.name))
  if (!name) return listed
  const sha1 = (await (await get(`${CENTRAL}${mavenPath(name)}.sha1`)).text()).trim().slice(0, 40)
  return { name, url: CENTRAL, sha1 }
}

async function loader() {
  const meta = 'https://meta.ornithemc.net/v3/versions/gen2'
  const [profile, upgrades] = await Promise.all([
    json(`${meta}/fabric-loader/${MINECRAFT}/${LOADER}/profile/json`),
    // Newer log4j, gson, fastutil and friends that Ornithe's instances replace the game's with.
    json(`${meta}/libraries/${MINECRAFT}`),
  ])
  return {
    version: LOADER,
    mainClass: profile.mainClass,
    jvmArgs: profile.arguments?.jvm ?? [],
    libraries: await Promise.all([...profile.libraries, ...upgrades].filter((l) => artifact(l.name) !== UNUSED).map(async (l) => library(await newest(l)))),
  }
}

async function java() {
  const targets = { 'macos-arm64': ['mac', 'aarch64'], 'macos-x64': ['mac', 'x64'], 'windows-x64': ['windows', 'x64'] }
  const platforms = {}
  for (const [platform, [os, arch]] of Object.entries(targets)) {
    const query = `image_type=jre&vendor=eclipse&os=${os}&architecture=${arch}`
    const [asset] = await json(`https://api.adoptium.net/v3/assets/latest/25/hotspot?${query}`)
    const file = asset.binary.package
    platforms[platform] = { release: asset.release_name, url: file.link, sha256: file.checksum, size: file.size }
  }
  return { major: 25, platforms }
}

async function mod(choice) {
  const api = 'https://api.modrinth.com/v2'
  const [project, version] = await Promise.all([
    json(`${api}/project/${choice.project}`),
    json(`${api}/version/${choice.version}`),
  ])
  check(choice, project, version)
  const file = version.files.find((f) => f.primary) ?? version.files[0]
  const data = await bytes(file.url)
  if (digest('sha512', data) !== file.hashes.sha512) throw new Error(`${choice.id} does not match its hash`)
  const author = await authorOf(project)
  return {
    id: choice.id,
    name: project.title,
    version: version.version_number,
    author,
    license: project.license.id.replace('LicenseRef-', ''),
    description: project.description,
    page: `https://modrinth.com/mod/${project.slug}`,
    file: file.filename,
    url: file.url,
    sha512: file.hashes.sha512,
    size: file.size,
    platforms: choice.platforms ?? ALL,
    required: choice.required ?? false,
    enabledByDefault: !choice.off,
    kind: choice.kind,
  }
}

/** A project belongs to a person or to an organisation. */
async function authorOf(project) {
  if (project.organization) {
    return (await json(`https://api.modrinth.com/v3/organization/${project.organization}`)).name
  }
  const members = await json(`https://api.modrinth.com/v2/project/${project.id}/members`)
  const owner = members.find((m) => m.role === 'Owner') ?? members[0]
  if (!owner) throw new Error(`${project.slug} has no listed author`)
  return owner.user.username
}

function check(choice, project, version) {
  if (version.project_id !== project.id) throw new Error(`${choice.id}: version belongs to another project`)
  if (project.license.id !== choice.licence) throw new Error(`${choice.id}: licence is now ${project.license.id}`)
  if (/polyform/i.test(project.license.id)) throw new Error(`${choice.id}: PolyForm licences are not used`)
  const chosen = new Set(MODS.map((m) => m.project))
  for (const dep of version.dependencies) {
    if (dep.dependency_type === 'required' && !chosen.has(dep.project_id)) {
      throw new Error(`${choice.id} needs Modrinth project ${dep.project_id}, which isn't listed`)
    }
  }
}

function argument(name) {
  const at = process.argv.indexOf(name)
  return at < 0 ? null : process.argv[at + 1]
}

/** Our own mod. Without a released jar the entry has no address and the game starts without it. */
async function gooseify(previous) {
  const jar = argument('--gooseify')
  const version = argument('--gooseify-version') ?? previous?.version ?? '0.1.0'
  const entry = {
    id: 'gooseify', name: 'Gooseify', version, author: 'G0Osey99', license: 'MIT',
    description: 'Menu, HUD editor, PvP mods and Hypixel stats',
    page: `https://github.com/${REPO}`, file: `gooseify-${version}.jar`,
    url: null, sha512: null, size: 0, platforms: ALL, required: true, enabledByDefault: true, kind: 'gooseify',
  }
  if (!jar) return previous ?? entry
  const data = await readFile(jar)
  const url = `https://github.com/${REPO}/releases/download/v${version}/${entry.file}`
  return { ...entry, url, sha512: digest('sha512', data), size: data.length }
}

/** Fetches the file a release carries a copy of, and gives the entry that points at that copy first. */
async function carry(entry, version) {
  if (artifact(entry.name) !== CARRIED) return entry
  const site = entry.mirror ?? entry.url
  const file = entry.path.split('/').at(-1)
  const data = await bytes(site)
  if (digest('sha1', data) !== entry.sha1) throw new Error(`${site} does not match its hash`)
  await mkdir(FILES, { recursive: true })
  await writeFile(`${FILES}/${file}`, data)
  return { ...entry, url: `https://github.com/${REPO}/releases/download/v${version}/${file}`, mirror: site }
}

/** What a release does: everything stays pinned as it was, but for our own mod and the file we carry. */
async function release() {
  const mods = previous.mods.map((m) => (m.id === 'gooseify' ? ours : m))
  const libraries = await Promise.all(previous.loader.libraries.map((l) => carry(l, ours.version)))
  return { ...previous, sequence, loader: { ...previous.loader, libraries }, mods }
}

async function previousManifest() {
  try {
    return JSON.parse(await readFile(OUT, 'utf8'))
  } catch (error) {
    if (error.code === 'ENOENT') return null
    throw error
  }
}

const previous = await previousManifest()
const ours = await gooseify(previous?.mods.find((m) => m.id === 'gooseify'))
// Grows with every release, so an older signed file can't be served in place of a newer one.
const sequence = Math.floor(Date.now() / 1000)

async function everything() {
  const [mc, fabric, runtime, ...mods] = await Promise.all([minecraft(), loader(), java(), ...MODS.map(mod)])
  return {
    schema: 1,
    sequence,
    minecraft: mc,
    loader: fabric,
    // Pylon carries LWJGL 3 behind the LWJGL 2 names, so LWJGL 2 must not be on the classpath.
    excludedLibraries: ['org.lwjgl.lwjgl:'],
    java: runtime,
    mods: [ours, ...mods],
    seeds: SEEDS,
  }
}

const manifest = process.argv.includes('--only-gooseify') ? await release() : await everything()
await writeFile(`${OUT}.tmp`, `${JSON.stringify(manifest, null, 2)}\n`)
await rename(`${OUT}.tmp`, OUT)
console.log(`wrote ${OUT}: Gooseify ${ours.version}, ${manifest.mods.length} mods, Java ${manifest.java.platforms['macos-arm64'].release}`)
