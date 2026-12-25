import { toAppError, type Backend, type FileKind } from './backend'
import type {
  Account, AppError, AppInfo, Commands, CrashSummary, GameState, ImportSource, LauncherUpdate,
  LogLine, Mod, NewsItem, Pack, Project, ProjectKind, Search, ServerStatus, Settings,
} from './ipc'
import { appendLog } from './logic/log'
import { jarsOnly, pngsOnly, zipsOnly } from './logic/mods'
import { afterSignIn, isBusy, playView, type PlayAction } from './logic/play'
import { Wardrobe } from './wardrobe.svelte'

export const HYPIXEL = 'mc.hypixel.net'
const DISMISSED_KEY = 'gooseify.dismissedCrash'
const TRIED_KEY = 'gooseify.triedUpdate'

export type Page = 'home' | 'mods' | 'packs' | 'skins' | 'settings'
export type View = 'installed' | 'browse'
export type SettingsSection = 'game' | 'updates' | 'import' | 'advanced' | 'about'
export type Loadable<T> = { state: 'loading' } | { state: 'ready'; value: T } | { state: 'failed'; error: AppError }
export type SignIn = { status: 'closed' } | { status: 'waiting' } | { status: 'failed'; error: AppError }
export type Notice = { tone: 'info' | 'caution' | 'bad'; title: string; detail: string }
export type UpdateCheck = 'unknown' | 'checking' | 'done' | 'failed'

export class Store {
  info = $state<AppInfo | null>(null)
  accounts = $state<Account[]>([])
  game = $state<GameState>({ phase: 'idle', installedVersion: null, latestVersion: null })
  settings = $state<Settings | null>(null)
  mods = $state<Mod[]>([])
  packs = $state<Pack[]>([])
  log = $state.raw<LogLine[]>([])
  server = $state<Loadable<ServerStatus>>({ state: 'loading' })
  news = $state<Loadable<NewsItem[]>>({ state: 'loading' })
  crash = $state<CrashSummary | null>(null)
  sources = $state<ImportSource[]>([])
  update = $state<LauncherUpdate | null>(null)
  updateCheck = $state<UpdateCheck>('unknown')
  updateProgress = $state<{ done: number; total: number } | null>(null)
  signIn = $state<SignIn>({ status: 'closed' })
  /** How many have worked, for whatever waits for one. */
  signIns = $state(0)
  notice = $state<Notice | null>(null)
  page = $state<Page>('home')
  views = $state<Record<ProjectKind, View>>({ mod: 'installed', resourcepack: 'installed' })
  /** What's being added from Modrinth, by project: 0 to 1, or null before its size is known. */
  adding = $state<Record<string, number | null>>({})
  section = $state<SettingsSection>('game')
  now = $state(Date.now())
  ready = $state(false)

  account = $derived(this.accounts.find((a) => a.active) ?? this.accounts[0])
  play = $derived(
    playView({ game: this.game, account: this.account, autoUpdate: this.settings?.autoUpdate ?? true, now: this.now }),
  )

  readonly wardrobe: Wardrobe
  private attempt = 0

  constructor(private backend: Backend) {
    this.wardrobe = new Wardrobe(this, backend)
  }

  async start(): Promise<void> {
    await this.listen()
    await Promise.all([this.loadCore(), this.loadCrash(), this.loadExtras()])
    this.ready = true
    void this.refreshServer()
    void this.loadNews()
    await this.checkUpdate()
    await this.updateItself()
  }

  private async listen(): Promise<void> {
    await this.backend.on('game-state', (game) => void this.gameChanged(game))
    await this.backend.on('game-log', (lines) => (this.log = appendLog(this.log, lines)))
    await this.backend.on('accounts', (accounts) => (this.accounts = accounts))
    await this.backend.on('add-progress', ({ id, done, total }) => {
      if (id in this.adding && total > 0) this.adding[id] = done / total
    })
    await this.backend.on('update-progress', (progress) => {
      if (this.updateProgress) this.updateProgress = progress
    })
    await this.backend.on('game-warning', (warning) => (this.notice = { tone: 'caution', ...warning }))
  }

  private async loadCore(): Promise<void> {
    await this.run(async () => {
      const call = this.backend.call.bind(this.backend)
      const [info, accounts, settings, game] = await Promise.all([
        call('app_info'), call('accounts_list'), call('settings_get'), call('game_state'),
      ])
      Object.assign(this, { info, accounts, settings, game })
    })
  }

  private async loadExtras(): Promise<void> {
    await this.run(async () => {
      this.mods = await this.backend.call('mods_list')
      this.packs = await this.backend.call('packs_list')
      this.sources = await this.backend.call('import_sources')
      this.log = await this.backend.call('game_log')
    })
  }

  private async gameChanged(game: GameState): Promise<void> {
    const ended = this.game.phase !== game.phase && (game.phase === 'idle' || game.phase === 'failed')
    this.game = game
    this.now = Date.now()
    if (!ended) return
    await this.loadCrash()
    await this.run(async () => {
      this.mods = await this.backend.call('mods_list')
      this.packs = await this.backend.call('packs_list')
    })
    // The launcher is often left open for days, so each game is a chance to look again.
    void this.loadNews()
    await this.checkUpdate()
    await this.updateItself()
  }

  /** Runs a command; a failure becomes a notice and the result is false. */
  async run(task: () => Promise<unknown>): Promise<boolean> {
    try {
      await task()
      return true
    } catch (error) {
      const { title, detail } = toAppError(error)
      this.notice = { tone: 'bad', title, detail }
      return false
    }
  }

  private async load<T>(task: () => Promise<T>): Promise<Loadable<T>> {
    try {
      return { state: 'ready', value: await task() }
    } catch (error) {
      return { state: 'failed', error: toAppError(error) }
    }
  }

  async refreshServer(): Promise<void> {
    this.server = await this.load(() => this.backend.call('server_status', { address: HYPIXEL }))
  }

  async loadNews(): Promise<void> {
    // What's on the screen stays there until there is something newer.
    const shown = this.news.state === 'ready' ? this.news : null
    if (!shown) this.news = { state: 'loading' }
    const loaded = await this.load(() => this.backend.call('news'))
    this.news = loaded.state === 'failed' && shown ? shown : loaded
  }

  async checkUpdate(): Promise<void> {
    this.updateCheck = 'checking'
    const result = await this.load(() => this.backend.call('update_check'))
    this.updateCheck = result.state === 'ready' ? 'done' : 'failed'
    if (result.state === 'ready') this.update = result.value
  }

  /**
   * Installs a new launcher right after opening or after a game. Each version is tried once: if it fails, or
   * installs without taking effect, the button in Settings is still there and the launcher doesn't restart forever.
   */
  private async updateItself(): Promise<void> {
    const version = this.update?.version
    const busy = isBusy(this.game) || this.signIn.status !== 'closed' || Object.keys(this.adding).length > 0
    if (!version || !this.settings?.autoUpdate || busy) return
    if (localStorage.getItem(TRIED_KEY) === version) return
    localStorage.setItem(TRIED_KEY, version)
    await this.installUpdate()
  }

  async installUpdate(): Promise<void> {
    this.updateProgress = { done: 0, total: 0 }
    // It only comes back if there was nothing to install or it failed; otherwise the launcher restarts.
    const ok = await this.run(() => this.backend.call('update_install'))
    this.updateProgress = null
    if (ok) await this.checkUpdate()
  }

  /** Stops the download. The button in Settings is still there. */
  async cancelUpdate(): Promise<void> {
    await this.run(() => this.backend.call('game_stop'))
  }

  async loadCrash(): Promise<void> {
    await this.run(async () => {
      const crash = await this.backend.call('crash_last')
      this.crash = crash && String(crash.at) !== localStorage.getItem(DISMISSED_KEY) ? crash : null
    })
  }

  dismissCrash(): void {
    if (this.crash) localStorage.setItem(DISMISSED_KEY, String(this.crash.at))
    this.crash = null
  }

  /** Takes the report as a promise so the clipboard write can start inside the click. */
  crashReport = (): Promise<string> => this.backend.call('crash_report')

  async playGame(server?: string): Promise<void> {
    if (!this.account || this.account.expired) return this.login()
    await this.run(() => this.backend.call('game_play', server ? { server } : {}))
  }

  async act(action: PlayAction): Promise<void> {
    if (action === 'play') return this.playGame()
    if (action === 'signin') return this.login()
    if (action === 'logs') return this.openSettings('advanced')
    if (action === 'settings') return this.openSettings('game')
    await this.run(() => this.backend.call(action === 'stop' ? 'game_stop' : 'game_repair'))
  }

  openSettings(section: SettingsSection): void {
    this.page = 'settings'
    this.section = section
  }

  async login(): Promise<void> {
    const attempt = ++this.attempt
    this.signIn = { status: 'waiting' }
    try {
      await this.backend.call('account_login')
      const accounts = await this.backend.call('accounts_list')
      if (attempt !== this.attempt) return
      this.accounts = accounts
      this.game = afterSignIn(this.game)
      this.signIn = { status: 'closed' }
      this.signIns++
    } catch (error) {
      if (attempt === this.attempt) this.signIn = { status: 'failed', error: toAppError(error) }
    }
  }

  async cancelLogin(): Promise<void> {
    const waiting = this.signIn.status === 'waiting'
    this.attempt++
    this.signIn = { status: 'closed' }
    if (waiting) await this.run(() => this.backend.call('account_login_cancel'))
  }

  /** The contract opens the browser only as part of signing in, so this starts over. */
  async reopenLogin(): Promise<void> {
    await this.cancelLogin()
    await this.login()
  }

  async selectAccount(uuid: string): Promise<void> {
    await this.run(async () => {
      this.accounts = await this.backend.call('account_select', { uuid })
      this.game = afterSignIn(this.game)
    })
  }

  async removeAccount(uuid: string): Promise<void> {
    await this.run(async () => (this.accounts = await this.backend.call('account_remove', { uuid })))
  }

  /** Shows the change at once and takes it back if the backend refuses. */
  async saveSettings(patch: Partial<Settings>): Promise<void> {
    const before = this.settings
    if (!before) return
    this.settings = { ...before, ...patch }
    const ok = await this.run(async () => (this.settings = await this.backend.call('settings_set', { patch })))
    if (!ok) this.settings = before
    else if (this.settings.channel !== before.channel) await Promise.all([this.checkUpdate(), this.loadNews()])
  }

  async toggleMod(id: string, enabled: boolean): Promise<void> {
    await this.run(async () => (this.mods = await this.backend.call('mod_set_enabled', { id, enabled })))
  }

  async removeMod(mod: Mod): Promise<void> {
    const ok = await this.run(async () => (this.mods = await this.backend.call('mod_remove', { id: mod.id })))
    if (ok) this.say(`Removed ${mod.name}`, 'The file is in the bin')
  }

  async addMods(paths: string[]): Promise<void> {
    const jars = jarsOnly(paths)
    if (jars.length === 0) {
      this.notice = { tone: 'bad', title: 'No mods in those files', detail: 'A mod is a .jar file' }
      return
    }
    const ok = await this.run(async () => (this.mods = await this.backend.call('mods_add', { paths: jars })))
    if (ok) this.say(jars.length === 1 ? 'Added 1 mod' : `Added ${jars.length} mods`, '')
  }

  async togglePack(id: string, enabled: boolean): Promise<void> {
    await this.run(async () => (this.packs = await this.backend.call('pack_set_enabled', { id, enabled })))
  }

  async removePack(pack: Pack): Promise<void> {
    const ok = await this.run(async () => (this.packs = await this.backend.call('pack_remove', { id: pack.id })))
    if (ok) this.say(`Removed ${pack.name}`, 'The file is in the bin')
  }

  async addPacks(paths: string[]): Promise<void> {
    const zips = zipsOnly(paths)
    if (zips.length === 0) {
      this.notice = { tone: 'bad', title: 'No resource packs in those files', detail: 'A resource pack is a .zip file' }
      return
    }
    const ok = await this.run(async () => (this.packs = await this.backend.call('packs_add', { paths: zips })))
    if (ok) this.say(zips.length === 1 ? 'Added 1 resource pack' : `Added ${zips.length} resource packs`, 'Switch it on to use it')
  }

  async choose(kind: FileKind): Promise<void> {
    await this.run(async () => {
      const paths = await this.backend.pick(kind)
      if (paths.length === 0) return
      if (kind === 'skin') await this.wardrobe.add(paths)
      else await (kind === 'mod' ? this.addMods(paths) : this.addPacks(paths))
    })
  }

  /** Files dropped on the window: zips are packs, pictures by themselves skins, anything else is taken for a mod. */
  async drop(paths: string[]): Promise<void> {
    const skins = pngsOnly(paths)
    if (skins.length > 0 && skins.length === paths.length) {
      this.page = 'skins'
      return this.wardrobe.add(skins)
    }
    const packs = zipsOnly(paths)
    const kind = packs.length > 0 && jarsOnly(paths).length === 0 ? 'resourcepack' : 'mod'
    this.page = kind === 'mod' ? 'mods' : 'packs'
    this.views[kind] = 'installed'
    if (kind === 'mod') await this.addMods(paths)
    if (packs.length > 0) await this.addPacks(packs)
  }

  search(search: Search): Promise<Loadable<{ total: number; items: Project[] }>> {
    return this.load(() => this.backend.call('browse_search', { search }))
  }

  /** Adds a project from Modrinth. True once it's in the game. */
  async add(kind: ProjectKind, project: Project): Promise<boolean> {
    if (project.id in this.adding) return false
    this.adding[project.id] = null
    const ok = await this.run(async () => {
      const { files, on, woken } = await this.backend.call('browse_add', { kind, id: project.id })
      if (kind === 'mod') this.mods = await this.backend.call('mods_list')
      else this.packs = await this.backend.call('packs_list')
      const others = files === 2 ? ', with 1 mod it needs' : files > 2 ? `, with ${files - 1} mods it needs` : ''
      const names = new Intl.ListFormat('en').format(woken)
      const again = woken.length > 0 ? `It needs ${names}, so ${woken.length === 1 ? "that's" : "they're"} switched on again. ` : ''
      const next = on ? 'It loads the next time you play' : 'Switch it on in the game under Options, Resource Packs'
      this.say(`Added ${project.name}${others}`, again + next)
    })
    delete this.adding[project.id]
    return ok
  }

  openUrl(url: string): void {
    void this.run(() => this.backend.call('open_url', { url }))
  }

  openFolder(folder: Parameters<Commands['open_folder']>[0]['folder']): void {
    void this.run(() => this.backend.call('open_folder', { folder }))
  }

  async importFrom(...args: Parameters<Commands['import_from']>): Promise<boolean> {
    return this.run(() => this.backend.call('import_from', ...args))
  }

  onFileDrop(drop: (paths: string[]) => void, over: (over: boolean) => void): Promise<() => void> {
    return this.backend.onFileDrop(drop, over)
  }

  windowAction(action: 'minimize' | 'close'): void {
    void this.run(() => this.backend.window[action]())
  }

  say(title: string, detail: string): void {
    this.notice = { tone: 'info', title, detail }
  }
}
