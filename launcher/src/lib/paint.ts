/** Draws skins on a canvas. Every side of a player is a flat picture, slanted, so this needs no 3D and no library. */
import type { SkinModel } from './ipc'
import { asWorn, FRAME, quads, SHADES, SHEET } from './logic/skin'

/** The same picture in each shade. */
type Sheets = HTMLCanvasElement[]

export interface Pose {
  model: SkinModel
  yaw: number
  pitch: number
}

function canvas(width: number, height: number): [HTMLCanvasElement, CanvasRenderingContext2D] {
  const made = Object.assign(document.createElement('canvas'), { width, height })
  return [made, made.getContext('2d', { willReadFrequently: true })!]
}

async function load(address: string, change: (pixels: Uint8ClampedArray) => Uint8ClampedArray): Promise<Sheets> {
  const image = new Image()
  image.src = address
  await image.decode()
  const [, reading] = canvas(image.naturalWidth, image.naturalHeight)
  reading.drawImage(image, 0, 0)
  const pixels = change(reading.getImageData(0, 0, image.naturalWidth, image.naturalHeight).data)
  const width = image.naturalWidth
  return SHADES.map((light) => {
    const [sheet, writing] = canvas(width, pixels.length / 4 / width)
    const shaded = writing.createImageData(sheet.width, sheet.height)
    shaded.data.set(pixels.map((value, i) => (i % 4 === 3 ? value : value * light)))
    writing.putImageData(shaded, 0, 0)
    return sheet
  })
}

const skins = new Map<string, Promise<Sheets>>()
const capes = new Map<string, Promise<Sheets>>()

function once(known: Map<string, Promise<Sheets>>, address: string, change: Parameters<typeof load>[1]): Promise<Sheets> {
  const sheets = known.get(address) ?? load(address, change)
  known.set(address, sheets)
  return sheets
}

export const skinSheets = (address: string): Promise<Sheets> => once(skins, address, asWorn)
export const capeSheets = (address: string): Promise<Sheets> => once(capes, address, (pixels) => pixels)

/** Fills the canvas with the player, `scale` of its pixels to one of the skin's. */
export function paint(target: HTMLCanvasElement, scale: number, skin: Sheets, cape: Sheets | null, { model, yaw, pitch }: Pose): void {
  target.width = Math.round(FRAME.width * scale)
  target.height = Math.round(FRAME.height * scale)
  const context = target.getContext('2d')!
  context.imageSmoothingEnabled = false
  // Sides that meet at an angle overlap a hair, or the page would shine through between them.
  const seam = yaw % 90 === 0 && pitch === 0 ? 0 : 0.4 / scale
  for (const quad of quads(model, cape !== null, yaw, pitch)) {
    const sheet = (quad.cape ? cape! : skin)[quad.shade]!
    const [u, v, w, h] = quad.source.map((n) => (n * sheet.width) / SHEET) as [number, number, number, number]
    const [, , width, height] = quad.source
    const [a, b, c, d] = [...quad.right, ...quad.down].map((n) => n * scale) as [number, number, number, number]
    context.setTransform(a, b, c, d, target.width / 2 + quad.at[0] * scale, target.height / 2 + quad.at[1] * scale)
    context.drawImage(sheet, u, v, w, h, -seam, -seam, width + 2 * seam, height + 2 * seam)
  }
}
