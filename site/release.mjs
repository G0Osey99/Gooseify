// Writes the version the website offers, its file sizes and whether it can update itself to data/release.json.
// The website's workflow runs it when a version goes live. That's the newest stable version. A beta is only offered for
// as long as there is no stable one.  node site/release.mjs [file]
import { writeFileSync } from 'node:fs'

const { GITHUB_API_URL = 'https://api.github.com', GITHUB_REPOSITORY = 'G0Osey99/Gooseify', GITHUB_TOKEN: token } = process.env
const ends = ['macos-arm64.dmg', 'macos-x64.dmg', 'windows-x64-setup.exe']

/** What GitHub has at this address, or null when there's nothing. */
async function releases(path) {
  const reply = await fetch(`${GITHUB_API_URL}/repos/${GITHUB_REPOSITORY}/releases${path}`, { headers: token ? { authorization: `Bearer ${token}` } : {} })
  if (reply.status === 404) return null
  if (!reply.ok) throw new Error(`GitHub answered ${reply.status}`)
  return reply.json()
}

// The launcher's stable channel reads the same one: GitHub's latest release, which is never a beta.
const stable = await releases('/latest')
const candidates = stable ? [stable] : (await releases('?per_page=10')).filter((r) => !r.draft)
// One that's still being tested has no latest.json. After going back, a release's own names an older version.
const latest = candidates.flatMap((r) => r.assets).find((a) => a.name === 'latest.json')
if (!latest) throw new Error('No release has gone live')
const { version, platforms } = await (await fetch(latest.browser_download_url)).json()
const { assets } = await releases(`/tags/v${version}`)
const files = Object.fromEntries(ends.map((end) => [end, assets.find((a) => a.name === `Gooseify-${version}-${end}`).size]))
writeFileSync(process.argv[2] ?? new URL('data/release.json', import.meta.url), JSON.stringify({ version, files, updates: Object.keys(platforms).length > 0 }, null, 2) + '\n')
console.log(`The website offers ${version}`)
