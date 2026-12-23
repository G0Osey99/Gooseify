// A small Bed Wars map of our own, as the game's own /fill commands. Pictures for the site are taken in it.
//   node site/shots/map.mjs > map.txt
import { fileURLToPath } from 'node:url'

const TEAMS = { red: 14, blue: 11, green: 5, yellow: 4 }

const blocks = new Map()
const key = (x, y, z) => `${x},${y},${z}`
const set = (x, y, z, block) => blocks.set(key(x, y, z), block)
const has = (x, y, z) => blocks.has(key(x, y, z))
const get = (x, y, z) => blocks.get(key(x, y, z))
const clear = (x, y, z) => blocks.delete(key(x, y, z))
function box(x1, y1, z1, x2, y2, z2, block) {
  for (let x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
    for (let y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
      for (let z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) set(x, y, z, block)
}

/** The same number for the same place every time, from 0 to 1. */
function hash(x, y, z = 0) {
  let h = (x * 374761393 + y * 668265263 + z * 2147483647) | 0
  h = Math.imul(h ^ (h >>> 13), 1274126177)
  return ((h ^ (h >>> 16)) >>> 0) / 4294967296
}
function noise(x, z, size, seed) {
  const gx = Math.floor(x / size), gz = Math.floor(z / size)
  const fx = x / size - gx, fz = z / size - gz
  const s = (t) => t * t * (3 - 2 * t)
  const row = (dz) => hash(gx, seed, gz + dz) * (1 - s(fx)) + hash(gx + 1, seed, gz + dz) * s(fx)
  return row(0) * (1 - s(fz)) + row(1) * s(fz)
}

function island(cx, top, cz, radius, depth, seed) {
  for (let d = 0; d <= depth; d++) {
    const shrink = Math.pow(1 - d / (depth + 1), 0.62)
    for (let x = -radius - 4; x <= radius + 4; x++) {
      for (let z = -radius - 4; z <= radius + 4; z++) {
        const edge = radius * shrink * (0.82 + noise(x + 40, z + 40, 5, seed) * 0.36) - (d > 2 ? noise(x, z, 3, seed + 7) * 3 : 0)
        if (Math.hypot(x, z) > edge) continue
        const speck = noise(x, z + d * 3, 3, seed + 3)
        const block = d === 0 ? 'grass' : d < 3 ? 'dirt' : speck > 0.66 ? 'stone 5' : speck < 0.3 ? 'cobblestone' : 'stone'
        set(cx + x, top - d, cz + z, block)
      }
    }
  }
}

function tree(x, y, z, height, spread, leaves, log) {
  for (let i = 0; i < height; i++) set(x, y + i, z, log)
  const cy = y + height
  for (let dx = -spread; dx <= spread; dx++)
    for (let dy = -2; dy <= spread - 1; dy++)
      for (let dz = -spread; dz <= spread; dz++) {
        const far = Math.hypot(dx, dy * 1.25, dz)
        if (far > spread + 0.25 || (far > spread - 0.9 && hash(x + dx, y + dy, z + dz) < 0.35)) continue
        if (!has(x + dx, cy + dy, z + dz)) set(x + dx, cy + dy, z + dz, leaves)
      }
}

function plants(cx, top, cz, radius, seed) {
  for (let x = -radius; x <= radius; x++)
    for (let z = -radius; z <= radius; z++) {
      if (get(cx + x, top, cz + z) !== 'grass' || has(cx + x, top + 1, cz + z)) continue
      const h = hash(cx + x, seed, cz + z)
      if (h < 0.16) set(cx + x, top + 1, cz + z, 'tallgrass 1')
      else if (h < 0.19) set(cx + x, top + 1, cz + z, `red_flower ${[0, 3, 8][Math.floor(h * 1000) % 3]}`)
      else if (h < 0.205) set(cx + x, top + 1, cz + z, 'yellow_flower')
    }
}

/** A team's island. `turn` is which way the middle lies: 0 south, 1 west, 2 north, 3 east. */
function base(cx, top, cz, team, turn, seed) {
  const c = TEAMS[team]
  island(cx, top, cz, 14, 17, seed)
  const at = (side, ahead) => [[-side, ahead], [-ahead, -side], [side, -ahead], [ahead, side]][turn]
  const put = (side, up, ahead, block) => { const [x, z] = at(side, ahead); set(cx + x, top + up, cz + z, block) }
  const fill = (s1, u1, a1, s2, u2, a2, block) => {
    for (let s = Math.min(s1, s2); s <= Math.max(s1, s2); s++)
      for (let u = u1; u <= u2; u++)
        for (let a = Math.min(a1, a2); a <= Math.max(a1, a2); a++) put(s, u, a, block)
  }
  // The path to the edge.
  for (let a = -6; a <= 13; a++) for (let s = -1; s <= 1; s++) {
    const [x, z] = at(s, a)
    if (has(cx + x, top, cz + z)) set(cx + x, top, cz + z, hash(x, 5, z) < 0.3 ? 'gravel' : hash(x, 6, z) < 0.5 ? 'stonebrick' : 'cobblestone')
  }
  // The generator's hut, open to the front.
  fill(-4, 0, -11, 4, 0, -6, 'stonebrick')
  for (const s of [-4, 4]) for (const a of [-11, -6]) fill(s, 1, a, s, 5, a, 'log2 1')
  fill(-3, 1, -11, 3, 4, -11, 'planks 5')
  for (const s of [-4, 4]) fill(s, 1, -10, s, 2, -7, 'planks 5')
  for (const s of [-4, 4]) fill(s, 3, -10, s, 4, -7, `stained_glass ${c}`)
  for (let i = 0; i <= 5; i++) {
    fill(-5 + i, 5 + i, -12, -5 + i, 5 + i, -5, i === 5 ? 'stonebrick' : `wool ${c}`)
    fill(5 - i, 5 + i, -12, 5 - i, 5 + i, -5, i === 5 ? 'stonebrick' : `wool ${c}`)
    if (i > 0) for (const a of [-11, -6]) fill(-5 + i, 5 + i - 1, a, 5 - i, 5 + i - 1, a, 'planks 5')
  }
  fill(-1, 0, -10, 1, 0, -8, 'iron_block')
  put(0, 4, -8, 'glowstone')
  // The bed: a few layers around it are already bought, on one side only so it can be seen.
  const [hx, hz] = at(0, 5), [fx, fz] = at(0, 4)
  fill(-2, 0, 3, 2, 0, 6, 'planks 5')
  const facing = { '0,1': 0, '-1,0': 1, '0,-1': 2, '1,0': 3 }[`${hx - fx},${hz - fz}`]
  set(cx + fx, top + 1, cz + fz, `bed ${facing}`)
  set(cx + hx, top + 1, cz + hz, `bed ${facing + 8}`)
  // Two shop stalls.
  for (const s of [-8, 8]) {
    fill(s - 1, 0, -2, s + 1, 0, 1, 'planks 1')
    for (const ds of [-1, 1]) for (const a of [-2, 1]) fill(s + ds, 1, a, s + ds, 2, a, 'spruce_fence')
    for (let ds = -1; ds <= 1; ds++) for (let a = -2; a <= 1; a++) put(s + ds, 3, a, a % 2 === 0 ? `wool ${c}` : 'wool')
    put(s, 1, -2, 'chest'); put(s + (s > 0 ? 1 : -1), 1, -1, 'crafting_table')
  }
  for (const [s, a, h, r] of [[-9, 7, 5, 3], [9, 6, 6, 3], [-10, -6, 5, 3], [10, -7, 4, 2]]) {
    const [x, z] = at(s, a)
    if (has(cx + x, top, cz + z)) tree(cx + x, top + 1, cz + z, h, r, 'leaves 4', 'log')
  }
  // Lanterns down the path.
  for (const s of [-3, 3]) for (const a of [9]) { put(s, 1, a, 'spruce_fence'); put(s, 2, a, 'spruce_fence'); put(s, 3, a, 'glowstone') }
  plants(cx, top, cz, 17, seed)
}

function middle(cx, top, cz) {
  island(cx, top, cz, 20, 24, 91)
  // A ruined arch over the emeralds.
  for (let a = 0; a < 360; a += 2) {
    const r = a * Math.PI / 180, x = Math.round(Math.cos(r) * 7), z = Math.round(Math.sin(r) * 7)
    set(cx + x, top, cz + z, 'stonebrick')
  }
  for (const [x, z] of [[-7, -7], [7, -7], [-7, 7], [7, 7]]) {
    const height = 9 - Math.floor(hash(x, 3, z) * 4)
    box(cx + x, top + 1, cz + z, cx + x + 1, top + height, cz + z + 1, 'stonebrick')
    for (let i = 0; i < 5; i++) set(cx + x + (i % 2), top + 2 + i, cz + z + ((i >> 1) % 2), ['stonebrick 1', 'stonebrick 2', 'mossy_cobblestone'][i % 3])
  }
  box(cx - 6, top + 9, cz - 7, cx + 8, top + 9, cz - 6, 'stonebrick')
  box(cx - 5, top + 9, cz + 7, cx + 1, top + 9, cz + 8, 'stonebrick')
  for (let i = 0; i < 7; i++) set(cx - 4 + i * 2, top + 10, cz - 7, 'stone_slab 5')
  for (const [x, z] of [[-3, 0], [3, 0]]) {
    box(cx + x - 1, top, cz + z - 1, cx + x + 1, top, cz + z + 1, 'stonebrick')
    set(cx + x, top + 1, cz + z, 'emerald_block')
  }
  for (const [x, z, h, r, birch] of [[-13, -4, 8, 4, 0], [13, 5, 9, 5, 0], [-9, 13, 6, 3, 1], [11, -11, 7, 4, 1], [0, 15, 7, 4, 0], [-15, 6, 5, 3, 1]])
    tree(cx + x, top + 1, cz + z, h, r, birch ? 'leaves 6' : 'leaves 4', birch ? 'log 2' : 'log')
  plants(cx, top, cz, 24, 17)
}

function diamonds(cx, top, cz, seed) {
  island(cx, top, cz, 7, 10, seed)
  box(cx - 1, top, cz - 1, cx + 1, top, cz + 1, 'stonebrick')
  set(cx, top + 1, cz, 'diamond_block')
  tree(cx + 4, top + 1, cz - 2, 4, 2, 'leaves 4', 'log')
  tree(cx - 3, top + 1, cz + 4, 5, 3, 'leaves 6', 'log 2')
  plants(cx, top, cz, 9, seed)
}

/** Wool from one place to another, as players bridge: two wide, with a few gaps at the sides. */
function bridge(x1, z1, x2, z2, y, colour) {
  const steps = Math.max(Math.abs(x2 - x1), Math.abs(z2 - z1)), across = Math.abs(x2 - x1) > Math.abs(z2 - z1)
  for (let i = 0; i <= steps; i++) {
    const x = Math.round(x1 + (x2 - x1) * i / steps), z = Math.round(z1 + (z2 - z1) * i / steps)
    if (!has(x, y, z)) set(x, y, z, `wool ${colour}`)
    const [sx, sz] = across ? [x, z + 1] : [x + 1, z]
    if (hash(i, colour, 2) > 0.22 && !has(sx, y, sz)) set(sx, y, sz, `wool ${colour}`)
  }
}

export function build() {
  base(0, 80, 0, 'red', 0, 11)
  base(66, 80, 66, 'green', 1, 23)
  base(-66, 80, 66, 'blue', 3, 37)
  base(0, 80, 132, 'yellow', 2, 53)
  middle(0, 82, 66)
  diamonds(38, 79, 28, 61)
  diamonds(-38, 79, 28, 67)
  diamonds(38, 79, 104, 71)
  diamonds(-38, 79, 104, 73)
  bridge(0, 13, 0, 32, 80, TEAMS.red)
  bridge(-52, 66, -32, 66, 80, TEAMS.blue)
  bridge(-3, 14, -31, 27, 80, TEAMS.red)
  return blocks
}

/** Boxes of one block, largest first by growing along x, then z, then y. What hangs on something else goes last. */
export function commands(model) {
  const left = new Map(model), out = [], late = []
  const hanging = /^(tallgrass|red_flower|yellow_flower|bed|torch)/
  const order = [...left.keys()].map((k) => k.split(',').map(Number)).sort((a, b) => a[1] - b[1] || a[2] - b[2] || a[0] - b[0])
  for (const [x, y, z] of order) {
    const block = left.get(key(x, y, z))
    if (!block) continue
    const same = (x1, x2, y1, y2, z1, z2) => {
      for (let i = x1; i <= x2; i++) for (let j = y1; j <= y2; j++) for (let k = z1; k <= z2; k++) if (left.get(key(i, j, k)) !== block) return false
      return true
    }
    let x2 = x, z2 = z, y2 = y
    while (same(x2 + 1, x2 + 1, y, y, z, z)) x2++
    while (same(x, x2, y, y, z2 + 1, z2 + 1)) z2++
    while (same(x, x2, y2 + 1, y2 + 1, z, z2)) y2++
    for (let i = x; i <= x2; i++) for (let j = y; j <= y2; j++) for (let k = z; k <= z2; k++) left.delete(key(i, j, k))
    const [name, data = '0'] = block.split(' ')
    const line = `server fill ${x} ${y} ${z} ${x2} ${y2} ${z2} minecraft:${name} ${data}`
    ;(hanging.test(name) ? late : out).push(line)
  }
  return [...out, ...late]
}

if (process.argv[1] === fileURLToPath(import.meta.url)) console.log(commands(build()).join('\n'))
