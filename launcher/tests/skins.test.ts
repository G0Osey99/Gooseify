import { describe, expect, it, vi } from 'vitest'
import type { Backend } from '../src/lib/backend'
import type { Account, Look, SavedSkin } from '../src/lib/ipc'
import { asWorn, facing, quads, SHEET, type Quad } from '../src/lib/logic/skin'
import { afterwards, obstacle } from '../src/lib/logic/wardrobe'
import { Store } from '../src/lib/store.svelte'

/** A picture where every pixel says where it is. */
function numbered(height: number, alpha = 255): Uint8ClampedArray {
  const pixels = new Uint8ClampedArray(SHEET * height * 4)
  for (let i = 0; i < pixels.length; i += 4) pixels.set([(i / 4) % SHEET, Math.floor(i / 4 / SHEET), 0, alpha], i)
  return pixels
}
const at = (pixels: Uint8ClampedArray, x: number, y: number) => [...pixels.slice((y * SHEET + x) * 4, (y * SHEET + x) * 4 + 4)]

describe('a skin as the game wears it', () => {
  it('gives an old skin a second arm and leg, mirrored', () => {
    const worn = asWorn(numbered(32))
    expect(worn).toHaveLength(SHEET * SHEET * 4)
    // The front of the leg and the arm.
    expect(at(worn, 20, 52)).toEqual([7, 20, 0, 255])
    expect(at(worn, 23, 63)).toEqual([4, 31, 0, 255])
    expect(at(worn, 36, 52)).toEqual([47, 20, 0, 255])
    // The outer side is on the other side now, the soles and the back stay below and behind.
    expect(at(worn, 24, 52)).toEqual([3, 20, 0, 255])
    expect(at(worn, 16, 52)).toEqual([11, 20, 0, 255])
    expect(at(worn, 24, 48)).toEqual([11, 16, 0, 255])
    expect(at(worn, 28, 52)).toEqual([15, 20, 0, 255])
  })

  it('leaves out outer layers without a see-through pixel, and lets nothing shine through the body', () => {
    const solid = asWorn(numbered(64))
    expect(at(solid, 40, 8)[3]).toBe(0)
    expect(at(solid, 20, 36)[3]).toBe(0)
    const picture = numbered(64)
    picture[(0 * SHEET + 32) * 4 + 3] = 0
    picture[(8 * SHEET + 8) * 4 + 3] = 0
    const worn = asWorn(picture)
    expect(at(worn, 40, 8)).toEqual([40, 8, 0, 255])
    expect(at(worn, 8, 8)[3]).toBe(255)
    expect(picture[(8 * SHEET + 8) * 4 + 3]).toBe(0)
  })
})

describe('folding a skin around the player', () => {
  const from = (quad: Quad) => quad.source.join()
  const round = (pair: [number, number]) => pair.map((n) => Math.round(n * 100) / 100 + 0)

  it('shows the front without a slant, at the right places', () => {
    const front = quads('classic', false, 0, 0)
    const face = front.find((q) => from(q) === '8,8,8,8')!
    expect([round(face.at), round(face.right), round(face.down)]).toEqual([[-4, -16], [1, 0], [0, 1]])
    // Their right arm is on the viewer's left.
    expect(round(front.find((q) => from(q) === '44,20,4,12')!.at)).toEqual([-8, -8])
    expect(round(front.find((q) => from(q) === '36,52,4,12')!.at)).toEqual([4, -8])
  })

  it('has three pixels to a slim arm', () => {
    const front = quads('slim', false, 0, 0)
    expect(round(front.find((q) => from(q) === '44,20,3,12')!.at)).toEqual([-7, -8])
    expect(front.some((q) => q.source[2] === 4 && q.source[0] === 44)).toBe(false)
  })

  it('shows the back mirrored and the cape over it', () => {
    const back = quads('classic', true, 180, 0)
    const body = back.findIndex((q) => from(q) === '32,20,8,12')
    const cape = back.findIndex((q) => q.cape && from(q) === '1,1,10,16')
    expect(round(back[body]!.at)).toEqual([-4, -8])
    expect(cape).toBeGreaterThan(body)
    expect(quads('classic', true, 0, 0).findIndex((q) => q.cape)).toBe(0)
  })

  it('draws what is nearer later', () => {
    const order = (yaw: number, pitch: number, near: string, far: string) => {
      const sides = quads('classic', false, yaw, pitch).map(from)
      expect(sides.indexOf(near)).toBeGreaterThan(sides.indexOf(far))
    }
    // Turned to the viewer's right, their right arm is nearest. From below, the feet are.
    order(40, 0, '40,20,4,12', '20,20,8,12')
    order(-40, 0, '40,52,4,12', '20,20,8,12')
    order(0, 30, '8,0,8,8', '20,20,8,12')
    order(0, -30, '8,16,4,4', '16,0,8,8')
  })

  it('says which side is in front', () => {
    expect([0, 90, 180, 270, 359, -90, 540].map(facing)).toEqual(['Front', 'Right side', 'Back', 'Left side', 'Front', 'Left side', 'Back'])
  })
})

const goose: Account = { uuid: 'g', name: 'Goose', active: true, expired: false }
const duck: Account = { uuid: 'd', name: 'Duck', active: false, expired: false }
const knight: SavedSkin = { id: 'k', name: 'Knight', model: 'classic', image: 'data:k' }
const look = (over: Partial<Look> = {}): Look => ({ uuid: 'g', skin: { image: 'data:old', model: 'slim', saved: null }, capes: [], ...over })
const problem = (code: string) => ({ code, title: 'Nope', detail: 'Do this' })
const reject = (code: string) => () => {
  throw problem(code)
}

async function wardrobe(replies: Record<string, () => unknown> = {}) {
  const all: Record<string, () => unknown> = { skins_list: () => [knight], look_get: () => look(), ...replies }
  const call = vi.fn(async (command: string, _args?: unknown) => all[command]?.())
  const store = new Store({ call, on: vi.fn(), pick: vi.fn(async () => ['/a/Knight.PNG']) } as unknown as Backend)
  store.accounts = [goose, duck]
  await store.wardrobe.open()
  return { store, wardrobe: store.wardrobe, call }
}

describe('what keeps a player from changing', () => {
  const failed = (code: string) => ({ state: 'failed' as const, error: problem(code) })
  it('names the one thing that helps', () => {
    expect(obstacle(undefined, { state: 'loading' })).toMatchObject({ title: 'Sign in to change your skin', action: 'signin' })
    expect(obstacle({ ...goose, expired: true }, { state: 'loading' })).toMatchObject({ title: 'Sign in again', action: 'signin' })
    expect(obstacle(goose, failed('auth-offline'))).toMatchObject({ title: 'Nope', action: null })
    expect(obstacle(goose, failed('auth-expired'))).toMatchObject({ action: 'signin' })
    expect(obstacle(goose, failed('too-many'))).toMatchObject({ tone: 'caution', action: 'retry' })
    expect(obstacle(goose, failed('offline'))).toMatchObject({ tone: 'bad', action: 'retry' })
    expect(obstacle(goose, { state: 'ready', value: look() })).toBeNull()
  })

  it('says who sees a change and when', () => {
    expect(afterwards({ kept: null }, false)).toBe('Others see it the next time you join a server')
    expect(afterwards({ kept: "Goose's skin" }, true)).toBe(
      "The one before is saved as Goose's skin. Others see it the next time you join a server. Restart the game to see it yourself",
    )
  })
})

describe('the wardrobe', () => {
  it('puts a skin on and shows how things are after it', async () => {
    const kept: SavedSkin = { id: 'o', name: "Goose's skin", model: 'slim', image: 'data:old' }
    const after = look({ skin: { image: 'data:k', model: 'classic', saved: 'k' } })
    const { store, wardrobe: w, call } = await wardrobe({ skin_wear: () => ({ look: after, skins: [kept, knight], kept: kept.name }) })
    expect(w.shown).toBeUndefined()
    w.chosen = 'k'
    await w.wear(knight)
    expect(call).toHaveBeenCalledWith('skin_wear', { uuid: 'g', id: 'k' })
    expect(w.worn).toEqual(after)
    expect(w.saved).toHaveLength(2)
    expect(store.notice).toMatchObject({ tone: 'info', title: 'Wearing Knight' })
    expect(store.notice?.detail).toContain("saved as Goose's skin")
  })

  it('keeps showing what is worn when a change is refused', async () => {
    const { store, wardrobe: w } = await wardrobe({ skin_wear: reject('refused') })
    await w.wear(knight)
    expect(w.worn).toEqual(look())
    expect(w).toMatchObject({ changing: false, ready: true })
    expect(store.notice).toMatchObject({ tone: 'bad', title: 'Nope' })
  })

  it('asks for nothing while there is an obstacle', async () => {
    const { wardrobe: w, call } = await wardrobe({ look_get: reject('auth-offline') })
    expect(w.obstacle?.action).toBeNull()
    // There is still something to look at.
    expect(w.shown?.id).toBe('k')
    await w.wear(knight)
    await w.takeOff()
    expect(call).not.toHaveBeenCalledWith('skin_wear', expect.anything())
    expect(call).not.toHaveBeenCalledWith('skin_take_off', expect.anything())
  })

  it('never shows the look of another account', async () => {
    const { store, wardrobe: w } = await wardrobe()
    expect(w.worn).not.toBeNull()
    store.accounts = [{ ...goose, active: false }, { ...duck, active: true }]
    expect(w.worn).toBeNull()
    // An answer about the first one that comes late.
    await w.loadLook()
    expect(w.worn).toBeNull()
  })

  it('does not take an answer from before a change for the news', async () => {
    let answer: (value: Look) => void = () => {}
    const slow = new Promise<Look>((resolve) => (answer = resolve))
    const replies = [() => look(), () => slow]
    const after = look({ skin: { image: 'data:k', model: 'classic', saved: 'k' } })
    const { wardrobe: w } = await wardrobe({ look_get: () => replies.shift()!(), skin_wear: () => ({ look: after, skins: [knight], kept: null }) })
    const again = w.loadLook()
    await w.wear(knight)
    answer(look())
    await again
    expect(w.worn).toEqual(after)
  })

  it('reads the accounts again when a sign-in turns out to be over', async () => {
    const { store, wardrobe: w } = await wardrobe({ look_get: reject('auth-expired'), accounts_list: () => [{ ...goose, expired: true }, duck] })
    expect(store.account?.expired).toBe(true)
    expect(w.obstacle).toMatchObject({ title: 'Sign in again', action: 'signin' })
  })

  it('adds pictures that are dropped, and nothing else', async () => {
    const added: SavedSkin = { ...knight, id: 'n', name: 'New' }
    const counts = [1, 0]
    const { store, wardrobe: w, call } = await wardrobe({ skins_add: () => ({ ids: ['n'], added: counts.shift()!, skins: [added, knight] }), mods_add: () => [] })
    // As if the page was never opened.
    w.saved = []
    await store.drop(['/a/New.PNG'])
    expect(call).toHaveBeenCalledWith('skins_add', { paths: ['/a/New.PNG'] })
    expect(store.page).toBe('skins')
    expect(w.shown?.name).toBe('New')
    expect(store.notice?.title).toBe('Added 1 skin')
    await store.choose('skin')
    expect(store.notice?.title).toBe('You have that skin already')
    await w.add(['/a/skin.jpg'])
    expect(store.notice).toMatchObject({ tone: 'bad', detail: 'A skin is a .png file' })
    await store.drop(['/a/mod.jar', '/a/picture.png'])
    expect(store.page).toBe('mods')
  })

  it('offers to save the worn skin again after its copy is deleted', async () => {
    const wearing = look({ skin: { image: 'data:k', model: 'classic', saved: 'k' } })
    const { wardrobe: w } = await wardrobe({ look_get: () => wearing, skin_remove: () => [] })
    expect(w.shown?.id).toBe('k')
    await w.remove(knight)
    expect(w.shown).toBeUndefined()
    expect(w.worn?.skin).toMatchObject({ image: 'data:k', saved: null })
  })
})
