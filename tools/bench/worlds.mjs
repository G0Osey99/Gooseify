// The playtest script that makes the two worlds tools/bench/run.sh measures in: the map the website's pictures are
// taken in, and an ordinary world from a fixed seed.   node tools/bench/worlds.mjs > worlds.txt
import { execFileSync } from 'node:child_process'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

const at = (path) => fileURLToPath(new URL(path, import.meta.url))
const map = execFileSync(process.execPath, [at('../../site/shots/map.mjs')], { encoding: 'utf8', maxBuffer: 1 << 24 })
console.log(`title
world void
inworld
server gamemode 1 @p
server tp @p 0.5 83 57.5 0 0
wait 40
${map}server time set 6000
wait 60
leave
wait 20
${readFileSync(at('natural-world.txt'), 'utf8')}`)
