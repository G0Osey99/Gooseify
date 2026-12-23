// Writes the newest release's version, file sizes and whether it can update itself to data/release.json.  node site/release.mjs
// The website's workflow runs it, so the download page always has the latest. Betas count.
import { writeFileSync } from 'node:fs'

const token = process.env.GITHUB_TOKEN
const reply = await fetch('https://api.github.com/repos/G0Osey99/Gooseify/releases?per_page=10', { headers: token ? { authorization: `Bearer ${token}` } : {} })
if (!reply.ok) throw new Error(`GitHub answered ${reply.status}`)
const ends = ['macos-arm64.dmg', 'macos-x64.dmg', 'windows-x64-setup.exe']
for (const release of (await reply.json()).filter((r) => !r.draft)) {
  const version = release.tag_name.replace(/^v/, '')
  const files = Object.fromEntries(ends.map((end) => [end, release.assets.find((a) => a.name === `Gooseify-${version}-${end}`)?.size]))
  if (Object.values(files).some((size) => !size)) continue // still uploading, or not a full release
  writeFileSync(new URL('data/release.json', import.meta.url), JSON.stringify({ version, files, updates: release.assets.some((a) => a.name === 'latest.json') }, null, 2) + '\n')
  console.log(`Newest release: ${version}`)
  process.exit()
}
throw new Error('No release has all three installers')
