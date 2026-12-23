// Averages the runs tools/bench/run.sh printed into data/bench.json.  node site/bench.mjs results.txt
import { readFileSync, writeFileSync } from 'node:fs'

const file = new URL('data/bench.json', import.meta.url)
const bench = JSON.parse(readFileSync(file, 'utf8'))
const names = { vanilla: 'vanilla', off: 'nomods', on: 'gooseify' }
const runs = {}
for (const line of readFileSync(process.argv[2], 'utf8').split('\n')) {
  const m = line.match(/^round \d+ (vanilla|off|on) (\S+).*avg=(\d+) low1=(\d+)/)
  if (!m) continue
  const scene = m[2] === 'void' || m[2] === 'harness-void' ? 'void' : 'natural'
  ;((runs[scene] ??= {})[names[m[1]]] ??= []).push([Number(m[3]), Number(m[4])])
}
const mean = (list) => Math.round(list.reduce((a, b) => a + b, 0) / list.length)
for (const scene of bench.scenes) {
  for (const [client, list] of Object.entries(runs[scene.id])) {
    const spread = Math.max(...list.map((r) => r[0])) / Math.min(...list.map((r) => r[0])) - 1
    console.log(scene.id, client, list.map((r) => r[0]).join(' '), `spread ${(spread * 100).toFixed(1)}%`)
    scene.runs[client] = { avg: mean(list.map((r) => r[0])), low1: mean(list.map((r) => r[1])) }
    bench.rounds = list.length
  }
}
writeFileSync(file, JSON.stringify(bench, null, 2) + '\n')
