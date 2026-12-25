// The contract between the interface and the Rust backend. Every command and event is listed here,
// with the exact names and shapes both sides use (camelCase JSON). Change both sides or neither.

export type Phase = 'idle' | 'checking' | 'downloading' | 'launching' | 'running' | 'failed'

export interface GameState {
  phase: Phase
  /** What's being done, for people: "Downloading Java", "Checking files". */
  step?: string
  /** Bytes, while downloading. */
  done?: number
  total?: number
  /** Unix milliseconds, while running. */
  startedAt?: number
  error?: AppError
  /** Version of the Gooseify mod that is installed; null before the first install. */
  installedVersion: string | null
  /** Newest version in the channel, once known. */
  latestVersion: string | null
}

/** Every failed command rejects with one of these. */
export interface AppError {
  /**
   * Stable, for code: "offline", "auth-cancelled", "auth-no-game", "auth-not-configured", "auth-expired", "auth-offline",
   * "refused", "too-many", "download", "disk", "java", "crash", "busy", "unknown".
   */
  code: string
  /** What happened, in one short sentence. */
  title: string
  /** What to do about it. */
  detail: string
}

export interface Account {
  uuid: string
  name: string
  active: boolean
  /** The saved sign-in no longer works; the player has to sign in again. */
  expired: boolean
}

export interface Settings {
  memoryMb: number
  width: number
  height: number
  fullscreen: boolean
  /** Extra Java arguments, as typed. */
  jvmArgs: string
  /** What the launcher does once the game is open. */
  afterLaunch: 'keep' | 'hide' | 'quit'
  autoUpdate: boolean
  channel: 'stable' | 'beta'
  reduceMotion: boolean
  /** Set after the welcome screens are finished. */
  onboarded: boolean
}

export type ModKind = 'gooseify' | 'performance' | 'library' | 'user'

export interface Mod {
  id: string
  name: string
  description: string
  version: string
  kind: ModKind
  enabled: boolean
  /** The game needs it, so it can't be turned off. */
  required: boolean
  author: string
  license: string
  /** Its page, when it has one. */
  url: string | null
}

export interface Pack {
  /** Its file name, which is what the game calls it. */
  id: string
  name: string
  description: string
  /** `pack.png` as a data address. */
  icon: string | null
  /** In use. The last one switched on is drawn over the others. */
  enabled: boolean
}

/** How wide the arms are: four pixels, or three. */
export type SkinModel = 'classic' | 'slim'

/** A skin in the launcher's own folder. */
export interface SavedSkin {
  id: string
  name: string
  model: SkinModel
  /** The picture as a data address. */
  image: string
}

export interface Cape {
  id: string
  name: string
  /** The picture as a data address. Null when it couldn't be fetched. */
  image: string | null
  active: boolean
}

/** What an account wears, and the capes it owns. */
export interface Look {
  uuid: string
  /** Null for an account that never had one. `saved` is its id in the library, when it's there. */
  skin: { image: string | null; model: SkinModel; saved: string | null } | null
  capes: Cape[]
}

/** How things are after a change. `kept` is the name the skin worn before was saved under, if it wasn't saved yet. */
export interface Outfit {
  look: Look
  skins: SavedSkin[]
  kept: string | null
}

export type ProjectKind = 'mod' | 'resourcepack'

/** A mod or resource pack on Modrinth that runs on 1.8.9. Everything in it was written by its author. */
export interface Project {
  id: string
  /** Its short name on Modrinth. */
  slug: string
  name: string
  description: string
  author: string
  downloads: number
  icon: string | null
  url: string
  /** "included" when Gooseify comes with it. */
  standing: 'new' | 'installed' | 'included'
}

export interface Search {
  kind: ProjectKind
  query: string
  /** One of Modrinth's categories: "16x", "combat". */
  category?: string
  offset: number
}

export type Folder = 'game' | 'mods' | 'resourcepacks' | 'screenshots' | 'logs'

/** Another launcher found on this computer whose settings can be brought over. */
export interface ImportSource {
  id: string
  name: string
  options: boolean
  servers: boolean
  resourcePacks: number
}

export interface ImportChoice {
  options: boolean
  servers: boolean
  resourcePacks: boolean
}

export interface ServerStatus {
  online: boolean
  players: number
  max: number
  pingMs: number
}

export interface NewsItem {
  version: string
  title: string
  /** Markdown, from the release notes. Untrusted: sanitise before showing it as HTML. */
  body: string
  /** ISO date. */
  date: string
  url: string
}

export interface LauncherUpdate {
  version: string
  notes: string
}

export interface CrashSummary {
  /** Unix milliseconds. */
  at: number
  /** The likely cause in a sentence, when it's a known one. */
  cause: string | null
  /** A mod the report points at, when it names one. */
  mod: string | null
}

export interface AppInfo {
  version: string
  os: 'macos' | 'windows' | 'linux'
  arch: string
  totalMemoryMb: number
}

export interface LogLine {
  level: 'info' | 'warn' | 'error'
  text: string
}

export interface Commands {
  app_info(): AppInfo

  accounts_list(): Account[]
  /** Opens the browser; resolves once the player has signed in there. */
  account_login(): Account
  account_login_cancel(): void
  /** For the next game. One that's open changes its account by itself, from its main menu. */
  account_select(args: { uuid: string }): Account[]
  account_remove(args: { uuid: string }): Account[]

  game_state(): GameState
  /** Installs or updates what's missing, then starts the game. `server` joins it directly. */
  game_play(args: { server?: string }): void
  /** Stops the download, the game or a launcher update. */
  game_stop(): void
  /** Checks every file against its hash and downloads what's wrong again. */
  game_repair(): void
  /** The last 2,000 lines of the running or last game. */
  game_log(): LogLine[]

  settings_get(): Settings
  settings_set(args: { patch: Partial<Settings> }): Settings

  mods_list(): Mod[]
  mod_set_enabled(args: { id: string; enabled: boolean }): Mod[]
  /** Copies jars into the mods folder. */
  mods_add(args: { paths: string[] }): Mod[]
  /** Only mods of kind "user". Moves the jar to the system's bin. */
  mod_remove(args: { id: string }): Mod[]

  packs_list(): Pack[]
  /** Refused while the game is open, as it saves its own list when it ends. */
  pack_set_enabled(args: { id: string; enabled: boolean }): Pack[]
  /** Copies zips into the resource packs folder. */
  packs_add(args: { paths: string[] }): Pack[]
  /** Moves the pack to the system's bin. */
  pack_remove(args: { id: string }): Pack[]

  /** The newest first. */
  skins_list(): SavedSkin[]
  /** Copies PNGs into the library. `ids` are theirs, also of the ones that were there already, which `added` leaves out. */
  skins_add(args: { paths: string[] }): { ids: string[]; added: number; skins: SavedSkin[] }
  skin_rename(args: { id: string; name: string }): SavedSkin[]
  /** For the next time it's worn. */
  skin_set_model(args: { id: string; model: SkinModel }): SavedSkin[]
  /** Moves the picture to the system's bin. */
  skin_remove(args: { id: string }): SavedSkin[]
  /** Asks Mojang what the account wears. The commands below change it there, or in the library, for that account. */
  look_get(args: { uuid: string }): Look
  /** Puts the skin worn now in the library. */
  look_save(args: { uuid: string }): Outfit
  /** Saves the skin worn before first, and changes nothing if that fails. So does `skin_take_off`. */
  skin_wear(args: { uuid: string; id: string }): Outfit
  /** Back to the skin Minecraft gives an account without one. */
  skin_take_off(args: { uuid: string }): Outfit
  /** One of the account's own, or null for none. */
  cape_wear(args: { uuid: string; id: string | null }): Look

  /** Twenty at a time, the most downloaded first until something is searched for. */
  browse_search(args: { search: Search }): { total: number; items: Project[] }
  /**
   * Downloads a project from Modrinth with what it needs. `on` is false when a pack still has to be switched on.
   * `woken` names the mods it needs that were here but off, and are on now.
   */
  browse_add(args: { kind: ProjectKind; id: string }): { files: number; on: boolean; woken: string[] }

  open_folder(args: { folder: Folder }): void
  open_url(args: { url: string }): void

  import_sources(): ImportSource[]
  import_from(args: { id: string; choice: ImportChoice }): void

  server_status(args: { address: string }): ServerStatus
  news(): NewsItem[]

  crash_last(): CrashSummary | null
  /** The report as text to paste in an issue: no tokens, no user name in paths, no chat. */
  crash_report(): string

  /** Null when the launcher is up to date. */
  update_check(): LauncherUpdate | null
  /** Downloads, checks the signature, installs and restarts. Comes back when it was stopped or had nothing to do. */
  update_install(): void
}

export interface Events {
  'game-state': GameState
  'game-log': LogLine[]
  /** They changed from inside the game. */
  accounts: Account[]
  /** Something the player should know, though the game goes on. */
  'game-warning': { title: string; detail: string }
  /** While `browse_add` downloads. Bytes. */
  'add-progress': { id: string; done: number; total: number }
  'update-progress': { done: number; total: number }
}
