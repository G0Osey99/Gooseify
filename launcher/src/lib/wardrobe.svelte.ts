import { toAppError, type Backend } from './backend'
import type { Cape, Look, Outfit, SavedSkin, SkinModel } from './ipc'
import { pngsOnly } from './logic/mods'
import { isBusy } from './logic/play'
import { afterwards, obstacle, seenBy } from './logic/wardrobe'
import type { Loadable, Store } from './store.svelte'

/** What the active account wears, and the skins kept on this computer. */
export class Wardrobe {
  saved = $state.raw<SavedSkin[]>([])
  look = $state.raw<Loadable<Look>>({ state: 'loading' })
  /** The saved skin being looked at. Null is the one worn now. */
  chosen = $state<string | null>(null)
  /** Mojang is being asked to change something. */
  changing = $state(false)

  /** Never another account's: a switch can come before an answer. */
  worn = $derived.by(() => {
    const { look } = this
    return look.state === 'ready' && look.value.uuid === this.store.account?.uuid ? look.value : null
  })
  obstacle = $derived.by(() => obstacle(this.store.account, this.look))
  /** The skin in the big picture. Undefined when that's the worn one and it isn't saved. */
  shown = $derived.by(() => {
    const found = this.saved.find((s) => s.id === (this.chosen ?? this.worn?.skin?.saved))
    // Without knowing what's worn there is still something to look at.
    return found ?? (this.obstacle && !this.worn ? this.saved[0] : undefined)
  })
  /** Whether Mojang can be asked for a change now. */
  ready = $derived.by(() => this.worn !== null && this.obstacle === null && !this.changing)

  /** Counts changes, so an answer to a question from before one is not taken for how things are now. */
  private changes = 0

  constructor(private store: Store, private backend: Backend) {}

  /** The page was opened, or the account is another one. */
  async open(): Promise<void> {
    await Promise.all([this.loadSaved(), this.loadLook()])
  }

  private async loadSaved(): Promise<void> {
    await this.store.run(async () => (this.saved = await this.backend.call('skins_list')))
  }

  async loadLook(): Promise<void> {
    const { account } = this.store
    if (!account || account.expired) return
    // What's on the screen stays there until there is something newer.
    if (!this.worn) this.look = { state: 'loading' }
    const before = this.changes
    const answer = await this.ask(() => this.backend.call('look_get', { uuid: account.uuid }))
    if (this.store.account?.uuid === account.uuid && before === this.changes) this.look = answer
  }

  private async ask<T>(task: () => Promise<T>): Promise<Loadable<T>> {
    try {
      return { state: 'ready', value: await task() }
    } catch (failure) {
      const error = toAppError(failure)
      // The backend marked the account. The menu shows that too.
      if (error.code === 'auth-expired') {
        await this.store.run(async () => (this.store.accounts = await this.backend.call('accounts_list')))
      }
      return { state: 'failed', error }
    }
  }

  /** One change at a time. A failure becomes a notice, and what's worn stays on the screen. */
  private async change<T>(task: (uuid: string) => Promise<T>, done: (value: T) => void): Promise<void> {
    const uuid = this.store.account?.uuid
    if (!uuid || !this.ready) return
    this.changing = true
    this.changes++
    const answer = await this.ask(() => task(uuid))
    this.changing = false
    if (answer.state === 'ready') return done(answer.value)
    if (answer.state === 'failed') {
      const { title, detail } = answer.error
      this.store.notice = { tone: 'bad', title, detail }
    }
  }

  private dress(outfit: Outfit): void {
    this.saved = outfit.skins
    this.show(outfit.look)
  }

  private show(look: Look): void {
    if (look.uuid === this.store.account?.uuid) this.look = { state: 'ready', value: look }
  }

  private get playing(): boolean {
    return isBusy(this.store.game)
  }

  async wear(skin: SavedSkin): Promise<void> {
    await this.change((uuid) => this.backend.call('skin_wear', { uuid, id: skin.id }), (outfit) => {
      this.dress(outfit)
      this.store.say(`Wearing ${skin.name}`, afterwards(outfit, this.playing))
    })
  }

  async takeOff(): Promise<void> {
    await this.change((uuid) => this.backend.call('skin_take_off', { uuid }), (outfit) => {
      this.dress(outfit)
      this.chosen = null
      this.store.say("Wearing Minecraft's own skin", afterwards(outfit, this.playing))
    })
  }

  async saveWorn(): Promise<void> {
    await this.change((uuid) => this.backend.call('look_save', { uuid }), (outfit) => {
      this.dress(outfit)
      this.store.say('Saved the skin you wear', outfit.kept ? `It's called ${outfit.kept}` : '')
    })
  }

  async wearCape(cape: Cape, on: boolean): Promise<void> {
    await this.change((uuid) => this.backend.call('cape_wear', { uuid, id: on ? cape.id : null }), (look) => {
      this.show(look)
      this.store.say(on ? `Wearing the ${cape.name} cape` : 'Wearing no cape', seenBy(this.playing))
    })
  }

  async add(paths: string[]): Promise<void> {
    const files = pngsOnly(paths)
    if (files.length === 0) {
      this.store.notice = { tone: 'bad', title: 'No skins in those files', detail: 'A skin is a .png file' }
      return
    }
    await this.store.run(async () => {
      const before = this.saved.length
      const { ids, skins } = await this.backend.call('skins_add', { paths: files })
      this.saved = skins
      this.chosen = ids[0] ?? this.chosen
      const added = skins.length - before
      if (added > 0) this.store.say(added === 1 ? 'Added 1 skin' : `Added ${added} skins`, 'Press Wear to put it on')
      else this.store.say(files.length === 1 ? 'You have that skin already' : 'You have those skins already', '')
    })
  }

  async rename(skin: SavedSkin, name: string): Promise<boolean> {
    return this.store.run(async () => (this.saved = await this.backend.call('skin_rename', { id: skin.id, name })))
  }

  async setModel(skin: SavedSkin, model: SkinModel): Promise<void> {
    await this.store.run(async () => (this.saved = await this.backend.call('skin_set_model', { id: skin.id, model })))
  }

  async remove(skin: SavedSkin): Promise<void> {
    const ok = await this.store.run(async () => (this.saved = await this.backend.call('skin_remove', { id: skin.id })))
    if (!ok) return
    this.chosen = null
    // The one worn now can be the one that's gone, and can then be saved again.
    if (this.worn?.skin?.saved === skin.id) {
      this.look = { state: 'ready', value: { ...this.worn, skin: { ...this.worn.skin, saved: null } } }
    }
    this.store.say(`Deleted ${skin.name}`, 'The picture is in the bin')
  }
}
