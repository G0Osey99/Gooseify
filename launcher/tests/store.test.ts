import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { Backend } from '../src/lib/backend'
import { Store } from '../src/lib/store.svelte'

const settings = { memoryMb: 3072, autoUpdate: true }

function fakeBackend(replies: Record<string, () => unknown>) {
  const call = vi.fn(async (command: string, _args?: unknown) => replies[command]?.())
  const backend = { call, on: vi.fn(), pick: vi.fn(), onFileDrop: vi.fn(), window: {} }
  return { store: new Store(backend as unknown as Backend), call, backend }
}

const reject = (code: string) => () => {
  throw { code, title: 'Nope', detail: 'Do this' }
}

describe('store', () => {
  it('asks for a sign-in instead of playing when signed out', async () => {
    const { store, call } = fakeBackend({ accounts_list: () => [] })
    await store.playGame('mc.hypixel.net')
    expect(call).toHaveBeenCalledWith('account_login')
    expect(call).not.toHaveBeenCalledWith('game_play', expect.anything())
  })

  it('joins a server directly when asked', async () => {
    const { store, call } = fakeBackend({})
    store.accounts = [{ uuid: 'u', name: 'n', active: true, expired: false }]
    await store.playGame('mc.hypixel.net')
    expect(call).toHaveBeenCalledWith('game_play', { server: 'mc.hypixel.net' })
  })

  it('takes a setting back when saving fails', async () => {
    const { store } = fakeBackend({ settings_set: reject('disk') })
    store.settings = { ...settings } as never
    await store.saveSettings({ memoryMb: 4096 })
    expect(store.settings).toMatchObject({ memoryMb: 3072 })
    expect(store.notice).toMatchObject({ tone: 'bad', title: 'Nope' })
  })

  it('can play again after signing in again', async () => {
    const accounts = [{ uuid: 'u', name: 'n', active: true, expired: false }]
    const { store } = fakeBackend({ accounts_list: () => accounts })
    store.game = { ...store.game, phase: 'failed', error: { code: 'auth-expired', title: 'T', detail: 'D' } }
    await store.login()
    expect(store.play.primary?.action).toBe('play')
  })

  it('follows a switch made inside the game', async () => {
    const { store, backend } = fakeBackend({
      accounts_list: () => [{ uuid: 'u', name: 'Goose', active: true, expired: false }], settings_get: () => settings,
      game_state: () => ({ phase: 'running' }), mods_list: () => [], import_sources: () => [], game_log: () => [], update_check: () => null,
    })
    await store.start()
    const heard = backend.on.mock.calls.find(([event]) => event === 'accounts')![1]
    heard([{ uuid: 'u', name: 'Goose', active: false, expired: false }, { uuid: 'd', name: 'Duck', active: true, expired: false }])
    expect(store.account?.name).toBe('Duck')
  })

  it('does not hang when there turns out to be no launcher update', async () => {
    const { store, call } = fakeBackend({ update_check: () => null })
    store.update = { version: '9', notes: '' }
    await store.installUpdate()
    expect(store).toMatchObject({ updateProgress: null, update: null })
    expect(call).toHaveBeenCalledWith('update_check')
  })

  describe('updating itself', () => {
    const open = async (over: Record<string, () => unknown> = {}) => {
      const fake = fakeBackend({
        settings_get: () => settings, accounts_list: () => [], mods_list: () => [], import_sources: () => [], game_log: () => [],
        game_state: () => ({ phase: 'idle', installedVersion: null, latestVersion: null }),
        update_check: () => ({ version: '9', notes: '' }), ...over,
      })
      await fake.store.start()
      return fake.call
    }
    beforeEach(() => {
      const saved = new Map<string, string>()
      vi.stubGlobal('localStorage', { getItem: (k: string) => saved.get(k) ?? null, setItem: (k: string, v: string) => saved.set(k, v) })
    })

    it('installs a new version once', async () => {
      expect(await open()).toHaveBeenCalledWith('update_install')
      expect(await open()).not.toHaveBeenCalledWith('update_install')
    })

    it('leaves it to the player with automatic updates off', async () => {
      expect(await open({ settings_get: () => ({ ...settings, autoUpdate: false }) })).not.toHaveBeenCalledWith('update_install')
    })

    it('never interrupts the game', async () => {
      const game_state = () => ({ phase: 'running', installedVersion: '1', latestVersion: '1' })
      expect(await open({ game_state })).not.toHaveBeenCalledWith('update_install')
    })
  })

  it('stops an update when asked and says when the game goes on without something', async () => {
    let stopped = () => {}
    const { store, call, backend } = fakeBackend({
      update_install: () => new Promise<void>((done) => (stopped = done)), game_stop: () => stopped(),
      accounts_list: () => [], settings_get: () => settings, game_state: () => ({ phase: 'idle' }), update_check: () => null,
    })
    await store.start()
    const handler = (event: string) => backend.on.mock.calls.find(([name]) => name === event)![1]
    const installing = store.installUpdate()
    handler('update-progress')({ done: 1, total: 2 })
    expect(store.updateProgress).toEqual({ done: 1, total: 2 })
    await store.cancelUpdate()
    await installing
    expect(call).toHaveBeenCalledWith('game_stop')
    handler('update-progress')({ done: 2, total: 2 })
    expect(store).toMatchObject({ updateProgress: null, notice: null })

    handler('game-warning')({ title: 'T', detail: 'D' })
    expect(store.notice).toEqual({ tone: 'caution', title: 'T', detail: 'D' })
  })

  it('updates itself after a game, unless something is being added', async () => {
    vi.stubGlobal('localStorage', { getItem: () => null, setItem: () => undefined })
    let update: unknown = null
    const { store, call, backend } = fakeBackend({
      settings_get: () => settings, accounts_list: () => [], mods_list: () => [], import_sources: () => [], game_log: () => [],
      game_state: () => ({ phase: 'running' }), update_check: () => update,
    })
    await store.start()
    update = { version: '10', notes: '' }
    const phase = backend.on.mock.calls.find(([event]) => event === 'game-state')![1] as (game: unknown) => void
    const checks = () => call.mock.calls.filter(([command]) => command === 'update_check').length

    store.adding = { pond: 0.5 }
    phase({ phase: 'idle' })
    await vi.waitFor(() => expect(store.update?.version).toBe('10'))
    phase({ phase: 'running' })
    store.adding = {}
    const before = checks()
    expect(call).not.toHaveBeenCalledWith('update_install')
    phase({ phase: 'idle' })
    await vi.waitFor(() => expect(call).toHaveBeenCalledWith('update_install'))
    expect(checks()).toBeGreaterThan(before)
  })

  it('looks for updates and release notes again after a change of channel', async () => {
    const { store, call } = fakeBackend({ settings_set: () => ({ ...settings, channel: 'stable' }) })
    store.settings = { ...settings, channel: 'beta' } as never
    await store.saveSettings({ channel: 'stable' })
    expect(call).toHaveBeenCalledWith('update_check')
    expect(call).toHaveBeenCalledWith('news')
  })

  it('gets new release notes after a game, and keeps the old ones if it can\'t', async () => {
    let answer: () => unknown = () => [{ version: '1' }]
    const { store, backend } = fakeBackend({
      news: () => answer(), accounts_list: () => [], settings_get: () => settings, game_state: () => ({ phase: 'running' }),
      mods_list: () => [], packs_list: () => [], import_sources: () => [], game_log: () => [], update_check: () => null,
    })
    await store.start()
    const gameChanged = backend.on.mock.calls.find(([event]) => event === 'game-state')![1]
    await vi.waitFor(() => expect(store.news).toMatchObject({ state: 'ready', value: [{ version: '1' }] }))
    answer = () => [{ version: '2' }]
    gameChanged({ phase: 'idle' })
    await vi.waitFor(() => expect(store.news).toMatchObject({ value: [{ version: '2' }] }))
    answer = reject('offline')
    await store.loadNews()
    expect(store.news).toMatchObject({ state: 'ready', value: [{ version: '2' }] })
  })

  it('keeps the sign-in error on screen', async () => {
    const { store } = fakeBackend({ account_login: reject('auth-no-game') })
    await store.login()
    expect(store.signIn).toMatchObject({ status: 'failed', error: { code: 'auth-no-game' } })
  })

  it('cancels a waiting sign-in and ignores its late result', async () => {
    let fail = () => {}
    const { store, call } = fakeBackend({
      account_login: () => new Promise((_, no) => (fail = () => no({ code: 'auth-cancelled', title: 'x', detail: '' }))),
    })
    const pending = store.login()
    await store.cancelLogin()
    fail()
    await pending
    expect(call).toHaveBeenCalledWith('account_login_cancel')
    expect(store.signIn).toEqual({ status: 'closed' })
  })

  it('refuses files that are not jars', async () => {
    const { store, call } = fakeBackend({})
    await store.addMods(['/tmp/pack.zip'])
    expect(call).not.toHaveBeenCalled()
    expect(store.notice?.tone).toBe('bad')
  })

  it('sorts dropped files into packs and mods', async () => {
    const { store, call } = fakeBackend({ packs_add: () => [], mods_add: () => [] })
    await store.drop(['/tmp/a.zip'])
    expect(store.page).toBe('packs')
    await store.drop(['/tmp/a.zip', '/tmp/b.jar'])
    expect(store.page).toBe('mods')
    expect(call.mock.calls.map(([command]) => command)).toEqual(['packs_add', 'mods_add', 'packs_add'])
  })

  it('adds from Modrinth and says what came along', async () => {
    let woken: string[] = []
    const { store } = fakeBackend({ browse_add: () => ({ files: 3, on: true, woken }), mods_list: () => [] })
    const project = { id: 'p', name: 'Pond' } as never
    expect(await store.add('mod', project)).toBe(true)
    expect(store.notice).toMatchObject({ title: 'Added Pond, with 2 mods it needs', detail: 'It loads the next time you play' })
    woken = ['Lens', 'Argentum']
    await store.add('mod', project)
    expect(store.notice?.detail).toBe("It needs Lens and Argentum, so they're switched on again. It loads the next time you play")
    expect(store.adding).toEqual({})
  })

  it('can try a failed one from Modrinth again', async () => {
    const { store } = fakeBackend({ browse_add: reject('download') })
    expect(await store.add('mod', { id: 'p', name: 'Pond' } as never)).toBe(false)
    expect(store).toMatchObject({ adding: {}, notice: { tone: 'bad', title: 'Nope' } })
  })
})
