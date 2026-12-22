import { describe, expect, it, vi } from 'vitest'
import type { Backend } from '../src/lib/backend'
import { Store } from '../src/lib/store.svelte'

const settings = { memoryMb: 3072, autoUpdate: true }

function fakeBackend(replies: Record<string, () => unknown>) {
  const call = vi.fn(async (command: string, _args?: unknown) => replies[command]?.())
  const backend = { call, on: vi.fn(), pickJars: vi.fn(), onFileDrop: vi.fn(), window: {} }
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

  it('does not hang when there turns out to be no launcher update', async () => {
    const { store, call } = fakeBackend({ update_check: () => null })
    store.update = { version: '9', notes: '' }
    await store.installUpdate()
    expect(store).toMatchObject({ updateProgress: null, update: null })
    expect(call).toHaveBeenCalledWith('update_check')
  })

  it('looks for updates and release notes again after a change of channel', async () => {
    const { store, call } = fakeBackend({ settings_set: () => ({ ...settings, channel: 'stable' }) })
    store.settings = { ...settings, channel: 'beta' } as never
    await store.saveSettings({ channel: 'stable' })
    expect(call).toHaveBeenCalledWith('update_check')
    expect(call).toHaveBeenCalledWith('news')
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
})
