/**
 * Mojang's side and the library of skins, for the browser. `?skins=none` starts without saved ones and `?look=` picks how
 * asking goes: `none` for an account with nothing, `slow`, or the code of an error. `?wear=<code>` makes only changes fail.
 */
import type { Commands, Look, SavedSkin, SkinModel } from './ipc'

type Area = [left: number, top: number, width: number, height: number]
type Paint = Record<string, Area[]>

const wait = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms))

function picture(height: number, paint: Paint): string {
  const canvas = Object.assign(document.createElement('canvas'), { width: 64, height })
  const context = canvas.getContext('2d')!
  for (const [colour, areas] of Object.entries(paint)) {
    context.fillStyle = colour
    for (const area of areas) context.fillRect(...area)
  }
  return canvas.toDataURL('image/png')
}

/** The base of every limb, unfolded: head, body, then arms and legs. */
const HEAD: Area[] = [[8, 0, 16, 8], [0, 8, 32, 8]]
const BODY: Area[] = [[20, 16, 16, 4], [16, 20, 24, 12]]
const ARMS: Area[] = [[44, 16, 8, 4], [40, 20, 16, 12], [36, 48, 8, 4], [32, 52, 16, 12]]
const LEGS: Area[] = [[4, 16, 8, 4], [0, 20, 16, 12], [20, 48, 8, 4], [16, 52, 16, 12]]
const FACE: Paint = { '#17181c': [[9, 11, 2, 2], [13, 11, 2, 2]], '#f0922b': [[10, 13, 4, 2]] }
const FEET: Area[] = [[0, 29, 16, 3], [16, 61, 16, 3], [8, 16, 4, 4], [24, 48, 4, 4]]

const goose = () => picture(64, {
  '#f1f1ee': [...HEAD, ...BODY, ...ARMS, ...LEGS], '#d5d6d3': [[32, 20, 8, 12], [24, 8, 8, 8], [40, 28, 16, 4], [32, 60, 16, 4]], ...FACE,
  '#e07f1c': FEET,
  // A scarf and a cap in the outer layer.
  '#3f7fd0': [[16, 36, 24, 3], [22, 39, 2, 5], [40, 0, 8, 8], [32, 8, 32, 2], [40, 10, 8, 1]],
})
const pilot = () => picture(64, {
  '#c98f63': HEAD, '#3b2a20': [[8, 0, 8, 8], [0, 8, 8, 5], [16, 8, 16, 7], [8, 8, 8, 2]], '#ffffff': [[9, 12, 2, 1], [13, 12, 2, 1]],
  '#2b4a3a': [[10, 12, 1, 1], [13, 12, 1, 1]], '#5a4632': BODY, '#7a5f42': [[44, 16, 6, 4], [40, 20, 14, 12], [36, 48, 6, 4], [32, 52, 14, 12]],
  '#2e3340': LEGS, '#17181c': FEET, '#d8b44a': [[32, 9, 32, 1], [41, 9, 6, 2]], '#8a2f2f': [[16, 36, 24, 2], [30, 38, 6, 9]],
})
const old = () => picture(32, {
  '#6d7f5e': [...HEAD, [8, 0, 16, 8]], '#17181c': [[9, 12, 2, 1], [13, 12, 2, 1]], '#44513a': BODY,
  '#5b6b4d': [[44, 16, 8, 4], [40, 20, 16, 12]], '#33302b': [[4, 16, 8, 4], [0, 20, 16, 12]], '#a8b89a': [[20, 24, 8, 2]],
})
const cape = (main: string, mark: string) => picture(32, { [main]: [[0, 0, 22, 17]], [mark]: [[3, 4, 6, 2], [5, 6, 2, 7], [14, 4, 6, 9]] })

const PROBLEMS: Record<string, [title: string, detail: string]> = {
  'auth-offline': ['This is an offline account', 'Skins and capes belong to Microsoft accounts. You can still look through your skins and add more'],
  'auth-expired': ['Your sign-in has expired', 'Sign in again to keep playing'],
  offline: ["Couldn't connect", 'Check your internet connection, then try again'],
  'too-many': ['Minecraft wants you to wait', 'Skins were changed or looked up too often. Try again in 3 minutes'],
  refused: ['Minecraft refused this skin', 'You still wear the one you had. Save the picture again in a skin editor, or try another'],
}

type SkinCommands = 'skins_list' | 'skins_add' | 'skin_rename' | 'skin_set_model' | 'skin_remove' | 'look_get' | 'look_save' | 'skin_wear' | 'skin_take_off' | 'cape_wear'

export function mockSkins(params: URLSearchParams, expire: (uuid: string) => void) {
  const problem = (code: string | null, uuid: string) => {
    if (!code || !(code in PROBLEMS)) return
    if (code === 'auth-expired') expire(uuid)
    throw { code, title: PROBLEMS[code]![0], detail: PROBLEMS[code]![1] }
  }
  const outcome = params.get('look')
  let count = 0
  const make = (name: string, model: SkinModel, image: string): SavedSkin => ({ id: `s${++count}`, name, model, image })
  let saved = params.get('skins') === 'none' ? [] : [make('Red scarf pilot', 'slim', pilot()), make('Marsh keeper', 'classic', old())]
  const bare = outcome === 'none'
  let skin: Look['skin'] = bare ? null : { image: goose(), model: 'classic', saved: null }
  let capes: Look['capes'] = bare ? [] : [
    { id: 'c1', name: 'Pond', image: cape('#2c5f8a', '#9cc7e6'), active: true },
    { id: 'c2', name: 'Harvest', image: cape('#7a4a1f', '#e2b45c'), active: false },
  ]

  const look = (uuid: string): Look => ({ uuid, skin, capes })
  const keep = (player = 'Gooseling') => {
    if (!skin?.image || saved.some((s) => s.id === skin?.saved)) return null
    const kept = make(`${player}'s skin`, skin.model, skin.image)
    saved = [kept, ...saved]
    skin = { ...skin, saved: kept.id }
    return kept.name
  }
  const change = async (uuid: string) => {
    await wait(500)
    problem(outcome, uuid)
    problem(params.get('wear'), uuid)
  }

  const commands: { [K in SkinCommands]: (args: Parameters<Commands[K]>[0]) => unknown } = {
    skins_list: () => saved,
    skins_add: ({ paths }) => {
      const added = paths.map((p) => make(p.split(/[\\/]/).pop()!.replace(/\.png$/i, ''), 'classic', goose()))
      saved = [...added, ...saved]
      return { ids: added.map((s) => s.id), added: added.length, skins: saved }
    },
    skin_rename: ({ id, name }) => (saved = saved.map((s) => (s.id === id ? { ...s, name } : s))),
    skin_set_model: ({ id, model }) => (saved = saved.map((s) => (s.id === id ? { ...s, model } : s))),
    skin_remove: ({ id }) => (saved = saved.filter((s) => s.id !== id)),
    look_get: async ({ uuid }) => {
      await wait(outcome === 'slow' ? 60_000 : 300)
      problem(outcome, uuid)
      return look(uuid)
    },
    look_save: async ({ uuid }) => {
      await change(uuid)
      const kept = keep()
      return { look: look(uuid), skins: saved, kept }
    },
    skin_wear: async ({ uuid, id }) => {
      await change(uuid)
      const kept = keep()
      const { model, image } = saved.find((s) => s.id === id)!
      skin = { image, model, saved: id }
      return { look: look(uuid), skins: saved, kept }
    },
    skin_take_off: async ({ uuid }) => {
      await change(uuid)
      const kept = keep()
      skin = null
      return { look: look(uuid), skins: saved, kept }
    },
    cape_wear: async ({ uuid, id }) => {
      await change(uuid)
      capes = capes.map((c) => ({ ...c, active: c.id === id }))
      return look(uuid)
    },
  }
  return commands
}
