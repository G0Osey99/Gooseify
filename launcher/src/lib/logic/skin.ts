/** How a player's skin is folded around their body, and where each side of it lands on the screen. No drawing here. */
import type { SkinModel } from '../ipc'

/** Skins are worked with at this size, old ones too. */
export const SHEET = 64
/** The player is 32 pixels tall. This leaves room for the outer layer and for turning. */
export const FRAME = { width: 20, height: 36 }
const MIDDLE = 16

type Vec = [x: number, y: number, z: number]
type Area = [left: number, top: number, width: number, height: number]

interface Box {
  /** The corner with the lowest numbers: x runs to the viewer's right, y up, z towards whoever faces the player. */
  at: Vec
  size: Vec
  /** Where its unfolded sides start in the picture. */
  sheet: [u: number, v: number]
  /** How far the outer layer stands off. */
  grow: number
  /** Hangs the other way round. */
  turned?: boolean
}

/** One side of a box on the screen, in skin pixels from the player's middle, y down. */
export interface Quad {
  cape: boolean
  /** 0 is lit, then darker. */
  shade: number
  source: Area
  /** Where its top left lands, and how far one pixel to the right and one down go from there. */
  at: [number, number]
  right: [number, number]
  down: [number, number]
}

/** How light each shade is. Front and back keep the skin's own colours. */
export const SHADES = [1, 0.82, 0.62]

/** Where the outer layers are. The game leaves one out when nothing in its area is see-through. */
const OUTER: Area[] = [[32, 0, 32, 32], [0, 32, 16, 16], [16, 32, 24, 16], [40, 32, 16, 16], [0, 48, 16, 16], [48, 48, 16, 16]]
const INNER: Area[] = [[0, 0, 32, 16], [0, 16, 64, 16], [16, 48, 32, 16]]

function eachPixel([left, top, width, height]: Area, visit: (alphaAt: number) => void): void {
  for (let y = top; y < top + height; y++) for (let x = left; x < left + width; x++) visit((y * SHEET + x) * 4 + 3)
}

/** Copies part of the picture, mirrored. */
function mirror(pixels: Uint8ClampedArray, [left, top, width, height]: Area, toLeft: number, toTop: number): void {
  for (let y = 0; y < height; y++) {
    for (let x = 0; x < width; x++) {
      const from = ((top + y) * SHEET + left + x) * 4
      pixels.set(pixels.subarray(from, from + 4), ((toTop + y) * SHEET + toLeft + width - 1 - x) * 4)
    }
  }
}

/** Old skins have one arm and one leg. The others are the same, mirrored. */
function secondLimb(pixels: Uint8ClampedArray, u: number, v: number, toU: number, toV: number): void {
  mirror(pixels, [u + 4, v, 4, 4], toU + 4, toV)
  mirror(pixels, [u + 8, v, 4, 4], toU + 8, toV)
  // The side that faced out still does.
  mirror(pixels, [u, v + 4, 4, 12], toU + 8, toV + 4)
  mirror(pixels, [u + 8, v + 4, 4, 12], toU, toV + 4)
  mirror(pixels, [u + 4, v + 4, 4, 12], toU + 4, toV + 4)
  mirror(pixels, [u + 12, v + 4, 4, 12], toU + 12, toV + 4)
}

/** The picture as 1.8.9 uses it: 64 by 64, nothing see-through on the body, and only outer layers that are layers. */
export function asWorn(picture: Uint8ClampedArray): Uint8ClampedArray {
  const pixels = new Uint8ClampedArray(SHEET * SHEET * 4)
  pixels.set(picture)
  if (picture.length < pixels.length) {
    secondLimb(pixels, 0, 16, 16, 48)
    secondLimb(pixels, 40, 16, 32, 48)
  }
  for (const area of OUTER) {
    let layered = false
    eachPixel(area, (i) => (layered ||= pixels[i]! < 128))
    if (!layered) eachPixel(area, (i) => (pixels[i] = 0))
  }
  for (const area of INNER) eachPixel(area, (i) => (pixels[i] = 255))
  return pixels
}

function part(at: Vec, size: Vec, inner: [number, number], outer: [number, number], grow = 0.25): [Box, Box] {
  return [{ at, size, sheet: inner, grow: 0 }, { at, size, sheet: outer, grow }]
}

const HEAD = part([-4, 24, -4], [8, 8, 8], [0, 0], [32, 0], 0.5)
const BODY = part([-4, 12, -2], [8, 12, 4], [16, 16], [16, 32])
const LEGS = [part([-4, 0, -2], [4, 12, 4], [0, 16], [0, 32]), part([0, 0, -2], [4, 12, 4], [16, 48], [0, 48])]
const CAPE: Box = { at: [-5, 8, -3.3], size: [10, 16, 1], sheet: [0, 0], grow: 0, turned: true }

function arms(model: SkinModel): [Box, Box][] {
  const width = model === 'slim' ? 3 : 4
  return [part([-4 - width, 12, -2], [width, 12, 4], [40, 16], [40, 32]), part([4, 12, -2], [width, 12, 4], [32, 48], [48, 48])]
}

interface Side {
  normal: Vec
  corner: Vec
  right: Vec
  down: Vec
  source: Area
  shade: number
}

function sides({ at, size, sheet: [u, v], grow, turned }: Box): Side[] {
  const [w, h, d] = size
  const [x0, y0, z0] = at.map((n) => n - grow) as Vec
  const [x1, y1, z1] = at.map((n, i) => n + size[i]! + grow) as Vec
  // One pixel of the picture, which the outer layer stretches a little.
  const [px, py, pz] = [(x1 - x0) / w, (y1 - y0) / h, (z1 - z0) / d]
  const front: Area = [u + d, v + d, w, h], back: Area = [u + 2 * d + w, v + d, w, h]
  const outer: Area = [u, v + d, d, h], inner: Area = [u + d + w, v + d, d, h]
  const drop: Vec = [0, -py, 0]
  return [
    { normal: [0, 0, 1], corner: [x0, y1, z1], right: [px, 0, 0], down: drop, source: turned ? back : front, shade: 0 },
    { normal: [0, 0, -1], corner: [x1, y1, z0], right: [-px, 0, 0], down: drop, source: turned ? front : back, shade: 0 },
    { normal: [-1, 0, 0], corner: [x0, y1, z0], right: [0, 0, pz], down: drop, source: turned ? inner : outer, shade: 1 },
    { normal: [1, 0, 0], corner: [x1, y1, z1], right: [0, 0, -pz], down: drop, source: turned ? outer : inner, shade: 1 },
    { normal: [0, 1, 0], corner: [x0, y1, z0], right: [px, 0, 0], down: [0, 0, pz], source: [u + d, v, w, d], shade: 0 },
    { normal: [0, -1, 0], corner: [x0, y0, z0], right: [px, 0, 0], down: [0, 0, pz], source: [u + d + w, v, w, d], shade: 2 },
  ]
}

const radians = (degrees: number) => (degrees * Math.PI) / 180

/**
 * Every side that shows, the furthest first. `yaw` turns the player's front to the viewer's right and `pitch` looks
 * down on them, both in degrees.
 */
export function quads(model: SkinModel, cape: boolean, yaw: number, pitch: number): Quad[] {
  const [sin, cos, rise, level] = [Math.sin(radians(yaw)), Math.cos(radians(yaw)), Math.sin(radians(pitch)), Math.cos(radians(pitch))]
  const toScreen = ([x, y, z]: Vec): [number, number] => [x * cos + z * sin, (z * cos - x * sin) * rise - y * level]
  const nearness = ([x, y, z]: Vec) => (z * cos - x * sin) * level + y * rise

  function draw(box: Box, facing: 1 | -1): Quad[] {
    return sides(box).filter((side) => nearness(side.normal) * facing > 1e-6).map((side) => {
      const [x, y, z] = side.corner
      return {
        cape: box === CAPE, shade: side.shade, source: side.source,
        at: toScreen([x, y - MIDDLE, z]), right: toScreen(side.right), down: toScreen(side.down),
      }
    })
  }
  // The far side of the outer layer shows through its holes.
  const whole = ([inner, outer]: [Box, Box]) => [...draw(outer, -1), ...draw(inner, 1), ...draw(outer, 1)]
  const across = (parts: [Box, Box][]) => (nearness([1, 0, 0]) > 0 ? parts : [...parts].reverse()).flatMap(whole)

  const [right, left] = arms(model)
  const above = rise >= 0
  const trunk = [across(LEGS), across([right!, BODY, left!])]
  const lower = (above ? trunk : trunk.reverse()).flat()
  const cloth = cape ? draw(CAPE, 1) : []
  const body = nearness([0, 0, 1]) > 0 ? [...cloth, ...lower] : [...lower, ...cloth]
  return above ? [...body, ...whole(HEAD)] : [...whole(HEAD), ...body]
}

/** What's in front at this angle, for people who can't see it. */
export function facing(yaw: number): string {
  const names = ['Front', 'Front and right', 'Right side', 'Back and right', 'Back', 'Back and left', 'Left side', 'Front and left']
  return names[Math.round((((yaw % 360) + 360) % 360) / 45) % 8]!
}
