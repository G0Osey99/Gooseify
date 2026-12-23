// Writes the version everyone gets now, its file sizes and whether it can update itself to data/release.json.
// The website's workflow runs it when a version goes live, so the download page has that one. Betas count.  node site/release.mjs
import { writeFileSync } from 'node:fs'

const token = process.env.GITHUB_TOKEN
const reply = await fetch('https://api.github.com/repos/G0Osey99/Gooseify/releases?per_page=10', { headers: token ? { authorization: `Bearer ${token}` } : {} })
if (!reply.ok) throw new Error(`GitHub answered ${reply.status}`)
const ends = ['macos-arm64.dmg', 'macos-x64.dmg', 'windows-x64-setup.exe']
const releases = (await reply.json()).filter((r) => !r.draft)
// One that's still being tested has no latest.json. After going back, the newest release's names an older version.
const latest = releases.flatMap((r) => r.assets).find((a) => a.name === 'latest.json')
if (!latest) throw new Error('No release has gone live')
const { version, platforms } = await (await fetch(latest.browser_download_url)).json()
const { assets } = releases.find((r) => r.tag_name === `v${version}`)
const files = Object.fromEntries(ends.map((end) => [end, assets.find((a) => a.name === `Gooseify-${version}-${end}`).size]))
writeFileSync(new URL('data/release.json', import.meta.url), JSON.stringify({ version, files, updates: Object.keys(platforms).length > 0 }, null, 2) + '\n')
console.log(`Everyone gets ${version}`)
