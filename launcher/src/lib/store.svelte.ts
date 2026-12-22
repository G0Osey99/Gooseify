import { toAppError, type Backend } from './backend'
import type {
  Account, AppError, AppInfo, Commands, CrashSummary, GameState, ImportSource, LauncherUpdate,
  LogLine, Mod, NewsItem, ServerStatus, Settings,
} from './ipc'
import { appendLog } from './logic/log'
import { jarsOnly } from './logic/mods'
import { afterSignIn, playView, type PlayAction } from './logic/play'

export const HYPIXEL = 'mc.hypixel.net'
const DISMISSED_KEY = 'gooseify.dismissedCrash'

export type Page = 'home' | 'mods' | 'settings'
export type SettingsSection = 'game' | 'updates' | 'import' | 'advanced' | 'about'
export type Loadable<T> = { state: 'loading' } | { state: 'ready'; value: T } | { state: 'failed'; error: AppError }
export type SignIn = { status: 'closed' } | { status: 'waiting' } | { status: 'failed'; error: AppError }
export type Notice = { tone: 'info' | 'bad'; title: string; detail: string }
export type UpdateCheck = 'unknown' | 'checking' | 'done' | 'failed'

export class Store {
  info = $state<AppInfo | null>(null)
  accounts = $state<Account[]>([])
  game = $state<GameState>({ phase: 'idle', installedVersion: null, latestVersion: null })
  settings = $state<Settings | null>(null)
  mods = $state<Mod[]>([])
  log = $state.raw<LogLine[]>([])
  server = $state<Loadable<ServerStatus>>({ state: 'loading' })
  news = $state<Loadable<NewsItem[]>>({ state: 'loading' })
  crash = $state<CrashSummary | null>(null)
  sources = $state<ImportSource[]>([])
  update = $state<LauncherUpdate | null>(null)
  updateCheck = $state<UpdateCheck>('unknown')
  updateProgress = $state<{ done: number; total: number } | null>(null)
  signIn = $state<SignIn>({ status: 'closed' })
  notice = $state<Notice | null>(null)
  page = $state<Page>('home')
  section = $state<SettingsSection>('game')
  now = $state(Date.now())
  ready = $state(false)

  account = $derived(this.accounts.find((a) => a.active) ?? this.accounts[0])
  play = $derived(
    playView({ game: this.game, account: this.account, autoUpdate: this.settings?.autoUpdate ?? true, now: this.now }),
  )

  private attempt = 0

  constructor(private backend: Backend) {}

  async start(): Promise<void> {
    await this.listen()
    await Promise.all([this.loadCore(), this.loadCrash(), this.loadExtras()])
    this.ready = true
    void this.refreshServer()
    void this.loadNews()
    void this.checkUpdate()
  }

  private async listen(): Promise<void> {
    await this.backend.on('game-state', (game) => void this.gameChanged(game))
    await this.backend.on('game-log', (lines) => (this.log = appendLog(this.log, lines)))
    await this.backend.on('update-progress', (progress) => (this.updateProgress = progress))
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
    await this.run(async () => (this.mods = await this.backend.call('mods_list')))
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
    this.news = { state: 'loading' }
    this.news = await this.load(() => this.backend.call('news'))
  }

  async checkUpdate(): Promise<void> {
    this.updateCheck = 'checking'
    const result = await this.load(() => this.backend.call('update_check'))
    this.updateCheck = result.state === 'ready' ? 'done' : 'failed'
    if (result.state === 'ready') this.update = result.value
  }

  async installUpdate(): Promise<void> {
    this.updateProgress = { done: 0, total: 0 }
    // It only comes back if there was nothing to install or it failed; otherwise the launcher restarts.
    const ok = await this.run(() => this.backend.call('update_install'))
    this.updateProgress = null
    if (ok) await this.checkUpdate()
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

  async chooseMods(): Promise<void> {
    await this.run(async () => {
      const paths = await this.backend.pickJars()
      if (paths.length > 0) await this.addMods(paths)
    })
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
