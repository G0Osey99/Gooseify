/**
 * A stand-in backend for the browser. `?scene=` picks the state, `?os=windows` the system and
 * `?login=<error code>` or `?login=wait` how signing in goes. `mockSkins.ts` has its own. Never
 * part of a production build.
 */
import type { Backend } from './backend'
import type { Account, Commands, Events, GameState, LogLine, Mod, NewsItem, Pack, Project, Search, Settings } from './ipc'
import { mockSkins } from './mockSkins'

const SCENES = ['fresh', 'ready', 'downloading', 'running', 'failed', 'update', 'signed-out', 'crash', 'offline'] as const
type Scene = (typeof SCENES)[number]

const MB = 1024 * 1024
const wait = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms))
const account: Account = { uuid: '5d0c', name: 'Gooseling', active: true, expired: false }
const MORE: Account[] = [
  { uuid: '71ab', name: 'PondPatrol', active: false, expired: false },
  { uuid: '90fe', name: 'MotherGoose', active: false, expired: true },
]

function mod(id: string, name: string, kind: Mod['kind'], version: string, author: string, license: string, description: string): Mod {
  const url = kind === 'user' ? null : `https://modrinth.com/mod/${id}`
  const required = kind === 'library' || kind === 'gooseify'
  return { id, name, kind, version, author, license, description, url, required, enabled: true }
}

const MODS: Mod[] = [
  mod('gooseify', 'Gooseify', 'gooseify', '0.9.0', 'G0Osey99', 'MIT', 'Menu, HUDs, PvP features and Hypixel stats'),
  mod('argentum', 'Argentum', 'performance', '2.4.1', 'Argentum team', 'LGPL-3.0', 'Draws the world faster'),
  mod('sarcio', 'Sarcio', 'performance', '1.3.0', 'Sarcio team', 'LGPL-3.0', 'Frees memory held by models and textures'),
  mod('pylon', 'Pylon', 'performance', '0.8.2', 'Ornithe', 'MIT', 'Runs the game on LWJGL 3, natively on Apple silicon'),
  mod('patcher', 'Entity culling', 'performance', '1.6.0', 'tr7zw', 'Custom', 'Skips drawing what you can’t see'),
  mod('fabric-loader', 'Fabric Loader', 'library', '0.17.2', 'FabricMC', 'Apache-2.0', 'Loads the mods'),
  mod('osl', 'Ornithe Standard Libraries', 'library', '0.14.0', 'Ornithe', 'Apache-2.0', 'Shared code the mods need'),
  mod('oneconfig', 'OneConfig', 'user', '1.12.1', 'reedwright', 'MIT', 'Settings for other mods'),
  mod('minimap', 'Block overlay', 'user', '1.2', 'pondhopper', 'MIT', 'Outlines the block you are looking at'),
]

const pack = (id: string, description: string, enabled = false): Pack => ({ id, name: id.replace(/\.zip$/, ''), description, icon: null, enabled })

const PACKS: Pack[] = [pack('Pond 16x.zip', 'Short swords, clean wool, low fire', true), pack('Reeds.zip', 'Soft colours, close to vanilla')]

function project(slug: string, name: string, author: string, downloads: number, description: string, standing: Project['standing'] = 'new'): Project {
  return { id: slug, slug, name, author, downloads, description, icon: null, url: `https://modrinth.com/project/${slug}`, standing }
}

/** Invented, apart from the names the pages treat specially. */
const PROJECTS: Record<Search['kind'], Project[]> = {
  mod: [
    project('asynclogger', 'AsyncLogger', 'pondhopper', 1_559_649, 'Writes the log on another thread', 'included'),
    project('smooth-ponds', 'Smooth Ponds', 'reedwright', 84_210, 'Water that joins up at the edges, with calmer waves and a clearer view of what is under it'),
    project('polyblur', 'PolyBlur', 'gosling', 31_004, 'Motion blur'),
    project('lily-map', 'Lily Map', 'pondhopper', 812, 'Shows map items larger while you hold them', 'installed'),
    ...Array.from({ length: 30 }, (_, i) => project(`example-${i}`, `Example mod ${i + 1}`, 'reedwright', 700 - i, 'Stands in for a mod')),
  ],
  resourcepack: [
    project('pond-16x', 'Pond 16x', 'reedwright', 402_118, 'Short swords, clean wool, low fire', 'installed'),
    project('marsh', 'Marsh', 'gosling', 9_950, 'Muted greens and browns for long evenings'),
    project('feather-gui', 'Feather GUI', 'pondhopper', 640, 'A dark inventory and hotbar'),
  ],
}

const NEWS: NewsItem[] = [
  {
    version: '0.9.0', title: 'The client', date: '2026-12-18', url: 'https://github.com/G0Osey99/Gooseify/releases',
    body: '## New\n\n- The launcher installs the game, Java and the mods\n- **HUD editor** with snapping\n- Sessions are kept for Bed Wars, SkyWars and Duels\n\n## Fixed\n\n- The overlay no longer covers the scoreboard at `GUI scale 4`',
  },
  { version: '0.8.3', title: 'Smoother frames', date: '2026-12-02', url: 'https://github.com/G0Osey99/Gooseify/releases', body: '- Faster lookups\n- Safer saved data' },
  { version: '0.8.0', title: 'More for each game', date: '2026-11-14', url: 'https://github.com/G0Osey99/Gooseify/releases', body: '- Duels and SkyWars columns' },
]

const LOG: LogLine[] = [
  { level: 'info', text: '[12:04:01] [main/INFO]: Loading Minecraft 1.8.9 with Fabric Loader 0.17.2' },
  { level: 'info', text: '[12:04:02] [main/INFO]: Loading 7 mods' },
  { level: 'warn', text: '[12:04:03] [main/WARN]: Reference map for mixin could not be read' },
  { level: 'info', text: '[12:04:05] [Render thread/INFO]: LWJGL 3.3.6' },
  { level: 'error', text: '[12:04:09] [Render thread/ERROR]: Unable to load model minecraft:missing' },
  { level: 'info', text: '[12:04:12] [Render thread/INFO]: Connecting to mc.hypixel.net, 25565' },
]

interface World {
  scene: Scene
  accounts: Account[]
  settings: Settings
  game: GameState
  mods: Mod[]
  packs: Pack[]
}

function gameFor(scene: Scene): GameState {
  const base: GameState = { phase: 'idle', installedVersion: '0.9.0', latestVersion: '0.9.0' }
  const error = (code: string, title: string, detail: string): GameState => ({ ...base, phase: 'failed', error: { code, title, detail } })
  if (scene === 'fresh') return { ...base, installedVersion: null }
  if (scene === 'update') return { ...base, latestVersion: '0.9.1' }
  if (scene === 'running') return { ...base, phase: 'running', startedAt: Date.now() - 754_000 }
  if (scene === 'downloading') return { ...base, phase: 'downloading', step: 'Downloading Java', done: 62 * MB, total: 214 * MB }
  if (scene === 'failed') return error('download', 'A download didn’t finish', 'Check your connection, then try again. What already arrived is kept')
  if (scene === 'crash') return error('crash', 'The game closed unexpectedly', 'Try again. If it keeps happening, repair the files')
  return base
}

function worldFor(scene: Scene): World {
  return {
    scene,
    accounts: scene === 'signed-out' || scene === 'fresh' ? [] : [{ ...account }, ...(scene === 'running' ? MORE : [])],
    settings: {
      memoryMb: 3072, width: 1280, height: 720, fullscreen: false, jvmArgs: '', afterLaunch: 'keep',
      autoUpdate: true, channel: 'stable', reduceMotion: false, onboarded: scene !== 'fresh',
    },
    game: gameFor(scene),
    mods: scene === 'fresh' ? [] : MODS.map((m) => ({ ...m })),
    packs: scene === 'fresh' ? [] : PACKS.map((p) => ({ ...p })),
  }
}

type Handlers = { [K in keyof Events]: ((payload: Events[K]) => void)[] }

export function createMock(params: URLSearchParams): Backend {
  const scene = SCENES.find((s) => s === params.get('scene')) ?? 'ready'
  const world = worldFor(scene)
  const handlers: Handlers = { 'game-state': [], 'game-log': [], accounts: [], 'game-warning': [], 'add-progress': [], 'update-progress': [] }
  let timer: ReturnType<typeof setInterval> | undefined
  let updating = false
  let cancelLogin: (() => void) | undefined

  function emit(patch: Partial<GameState>) {
    world.game = { ...world.game, error: undefined, ...patch }
    for (const handler of handlers['game-state']) handler(world.game)
  }

  function download(done: number, total: number) {
    clearInterval(timer)
    emit({ phase: 'downloading', step: 'Downloading Java', done, total })
    timer = setInterval(() => {
      done = Math.min(total, done + 3 * MB)
      if (done < total) return emit({ done })
      clearInterval(timer)
      void launch()
    }, 400)
  }

  async function launch() {
    emit({ phase: 'launching', step: undefined, installedVersion: world.game.latestVersion })
    await wait(1200)
    if (world.game.phase === 'launching') emit({ phase: 'running', startedAt: Date.now() })
  }

  async function play() {
    emit({ phase: 'checking', step: 'Checking files' })
    await wait(700)
    if (world.game.phase !== 'checking') return
    if (world.game.installedVersion === world.game.latestVersion) return launch()
    download(0, 214 * MB)
  }

  async function login(): Promise<Account> {
    const outcome = params.get('login')
    await new Promise<void>((resolve, reject) => {
      cancelLogin = () => reject({ code: 'auth-cancelled', title: 'Sign-in was cancelled', detail: 'Try again when you’re ready' })
      if (outcome !== 'wait') setTimeout(resolve, 900)
    })
    if (outcome) throw LOGIN_ERRORS[outcome] ?? LOGIN_ERRORS.unknown
    world.accounts = [...world.accounts.filter((a) => a.uuid !== account.uuid).map((a) => ({ ...a, active: false })), { ...account }]
    return account
  }

  function online<T>(value: T): T {
    if (scene === 'offline') throw { code: 'offline', title: 'You’re offline', detail: 'Check your connection, then try again' }
    return value
  }

  const commands: { [K in keyof Commands]: (args: never) => unknown } = {
    ...mockSkins(params, (uuid) => (world.accounts = world.accounts.map((a) => (a.uuid === uuid ? { ...a, expired: true } : a)))),
    app_info: () => ({ version: '0.1.0', os: params.get('os') === 'windows' ? 'windows' : 'macos', arch: 'arm64', totalMemoryMb: 16384 }),
    accounts_list: () => world.accounts,
    account_login: login,
    account_login_cancel: () => cancelLogin?.(),
    account_select: ({ uuid }: { uuid: string }) => (world.accounts = world.accounts.map((a) => ({ ...a, active: a.uuid === uuid }))),
    account_remove: ({ uuid }: { uuid: string }) => {
      const left = world.accounts.filter((a) => a.uuid !== uuid)
      return (world.accounts = left.some((a) => a.active) ? left : left.map((a, i) => ({ ...a, active: i === 0 })))
    },
    game_state: () => world.game,
    game_play: () => void play(),
    game_stop: () => {
      updating = false
      clearInterval(timer)
      emit({ phase: 'idle' })
    },
    game_repair: () => download(0, 40 * MB),
    game_log: () => (world.game.phase === 'running' || scene === 'crash' ? LOG : []),
    settings_get: () => world.settings,
    settings_set: ({ patch }: { patch: Partial<Settings> }) => (world.settings = { ...world.settings, ...patch }),
    mods_list: () => world.mods,
    mod_set_enabled: ({ id, enabled }: { id: string; enabled: boolean }) =>
      (world.mods = world.mods.map((m) => (m.id === id ? { ...m, enabled } : m))),
    mods_add: ({ paths }: { paths: string[] }) => {
      const added = paths.map((p) => mod(p, p.split(/[\\/]/).pop()!.replace(/\.jar$/i, ''), 'user', '1.0', 'Unknown', '', ''))
      return (world.mods = [...world.mods, ...added])
    },
    mod_remove: ({ id }: { id: string }) => (world.mods = world.mods.filter((m) => m.id !== id)),
    packs_list: () => world.packs,
    pack_set_enabled: ({ id, enabled }: { id: string; enabled: boolean }) =>
      (world.packs = world.packs.map((p) => (p.id === id ? { ...p, enabled } : p))),
    packs_add: ({ paths }: { paths: string[] }) => (world.packs = [...world.packs, ...paths.map((p) => pack(p.split(/[\\/]/).pop()!, ''))]),
    pack_remove: ({ id }: { id: string }) => (world.packs = world.packs.filter((p) => p.id !== id)),
    browse_search: async ({ search }: { search: Search }) => {
      await wait(250)
      const text = search.query.trim().toLowerCase()
      const found = online(PROJECTS[search.kind]).filter((p) => `${p.name} ${p.description}`.toLowerCase().includes(text))
      return { total: found.length, items: found.slice(search.offset, search.offset + 20) }
    },
    browse_add: async ({ kind, id }: { kind: Search['kind']; id: string }) => {
      const { name, author, description } = PROJECTS[kind].find((p) => p.id === id)!
      for (let done = 0; done <= 10; done += 2) {
        for (const handler of handlers['add-progress']) handler({ id, done, total: 10 })
        await wait(200)
      }
      if (kind === 'mod') world.mods = [...world.mods, mod(id, name, 'user', '1.0', author, '', description)]
      else world.packs = [pack(`${name}.zip`, description, true), ...world.packs]
      return { files: kind === 'mod' ? 2 : 1, on: true, woken: [] }
    },
    open_folder: () => undefined,
    open_url: ({ url }: { url: string }) => void window.open(url, '_blank', 'noopener'),
    import_sources: () =>
      scene === 'fresh' || scene === 'ready'
        ? [{ id: 'vanilla', name: 'Minecraft Launcher', options: true, servers: true, resourcePacks: 3 }]
        : [],
    import_from: () => wait(600),
    server_status: () => online({ online: true, players: 42_118, max: 200_000, pingMs: 38 }),
    news: () => online(NEWS),
    crash_last: () => (scene === 'crash' ? { at: Date.now() - 2 * 3_600_000, cause: 'The game ran out of memory. Give it more under Settings, Game', mod: null } : null),
    crash_report: () => 'Gooseify 0.9.0, Minecraft 1.8.9\njava.lang.OutOfMemoryError',
    update_check: () => online(scene === 'update' ? { version: '0.2.0', notes: '- Faster first install\n- Fixes sign-in on Windows' } : null),
    update_install: async () => {
      updating = true
      for (let done = 0; done <= 18 * MB && updating; done += 3 * MB) {
        for (const handler of handlers['update-progress']) handler({ done, total: 18 * MB })
        await wait(300)
      }
    },
  }

  return {
    call: async (command, ...args) => commands[command](args[0] as never) as never,
    on: async (event, handler) => {
      handlers[event].push(handler as never)
      return () => {}
    },
    pick: async (kind) => [`/Users/player/Downloads/${{ mod: 'Waypoints.jar', resourcepack: 'Willow.zip', skin: 'Snow goose.png' }[kind]}`],
    onFileDrop: async (drop, over) => browserDrop(drop, over),
    window: { minimize: async () => {}, close: async () => {} },
  }
}

const problem = (code: string, title: string, detail: string) => ({ code, title, detail })

const LOGIN_ERRORS: Record<string, ReturnType<typeof problem>> = {
  offline: problem('offline', 'You’re offline', 'Check your connection, then try again'),
  'auth-cancelled': problem('auth-cancelled', 'Sign-in was cancelled', 'Open the browser again when you’re ready'),
  'auth-no-game': problem('auth-no-game', 'This account doesn’t own Minecraft', 'Sign in with the account that bought Minecraft: Java Edition'),
  'auth-not-configured': problem('auth-not-configured', 'Sign-in isn’t set up in this build', 'Get the latest release from the project page'),
  'auth-expired': problem('auth-expired', 'The sign-in expired', 'Sign in again'),
  unknown: problem('unknown', 'Sign-in didn’t work', 'Try again in a minute'),
}

/** The browser only knows file names, which is enough to see the drop state. */
function browserDrop(drop: (paths: string[]) => void, over: (over: boolean) => void): () => void {
  const listeners: Record<string, (event: DragEvent) => void> = {
    dragover: (e) => (e.preventDefault(), over(true)),
    dragleave: (e) => !e.relatedTarget && over(false),
    drop: (e) => (e.preventDefault(), drop([...(e.dataTransfer?.files ?? [])].map((f) => f.name))),
  }
  for (const [name, listener] of Object.entries(listeners)) window.addEventListener(name, listener as EventListener)
  return () => {
    for (const [name, listener] of Object.entries(listeners)) window.removeEventListener(name, listener as EventListener)
  }
}
