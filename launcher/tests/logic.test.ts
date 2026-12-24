import { readdirSync, readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import type { Account, GameState, Mod, Project } from '../src/lib/ipc'
import { formatBytes, formatDuration, formatGb, formatWhen, pingTone } from '../src/lib/logic/format'
import { memoryAdvice, memoryBounds, memoryMarks, recommendMemory } from '../src/lib/logic/memory'
import { parseInline, parseMarkdown, safeUrl } from '../src/lib/logic/markdown'
import { playView } from '../src/lib/logic/play'
import { DISCORD_URL } from '../src/lib/credits'
import { signInProblem } from '../src/lib/logic/signin'
import { BUILT_IN, builtIn, formatDownloads, joined } from '../src/lib/logic/browse'
import { groupMods, jarsOnly } from '../src/lib/logic/mods'
import { appendLog, filterLog, LOG_LIMIT } from '../src/lib/logic/log'

const account: Account = { uuid: 'u', name: 'Gooseling', active: true, expired: false }
const game = (patch: Partial<GameState> = {}): GameState => ({
  phase: 'idle', installedVersion: '0.9.0', latestVersion: '0.9.0', ...patch,
})
const view = (patch: Partial<GameState> = {}, who: Account | undefined = account, autoUpdate = true) =>
  playView({ game: game(patch), account: who, autoUpdate, now: 100_000 })

describe('play surface', () => {
  it('asks for a sign-in before anything else', () => {
    const signedOut = playView({ game: game(), account: undefined, autoUpdate: true, now: 0 })
    expect(signedOut.primary).toEqual({ label: 'Sign in', action: 'signin' })
    expect(view({}, { ...account, expired: true }).kind).toBe('expired')
  })
  it('labels install, ready and update', () => {
    expect(view({ installedVersion: null }).primary?.label).toBe('Install and play')
    expect(view().primary?.label).toBe('Play')
    expect(view({ latestVersion: '0.9.1' }).primary?.label).toBe('Update and play')
    expect(view({ latestVersion: '0.9.1' }, account, false).primary?.label).toBe('Play')
  })
  it('shows bytes and step while downloading', () => {
    const v = view({ phase: 'downloading', done: 1024 * 1024, total: 4 * 1024 * 1024, step: 'Downloading Java' })
    expect(v.progress).toEqual({ value: 0.25, text: '1.0 MB of 4.0 MB' })
    expect(v.title).toBe('Downloading 25%')
    expect(v.detail).toBe('Downloading Java')
  })
  it('counts time and offers Stop while running', () => {
    const v = view({ phase: 'running', startedAt: 25_000 })
    expect(v.detail).toContain('1:15')
    expect(v.secondary[0]).toEqual({ label: 'Stop', action: 'stop' })
  })
  it('says what to do after each failure', () => {
    const failed = (code: string) => view({ phase: 'failed', error: { code, title: 'T', detail: 'D' } })
    expect(failed('auth-expired').primary?.action).toBe('signin')
    expect(failed('java').secondary.map((b) => b.action)).toEqual(['settings', 'repair'])
    expect(failed('download').primary?.label).toBe('Try again')
  })
})

describe('formatting', () => {
  it('formats bytes, time and memory', () => {
    expect(formatBytes(0)).toBe('0 B')
    expect(formatBytes(1536)).toBe('2 KB')
    expect(formatBytes(1.5 * 1024 ** 3)).toBe('1.5 GB')
    expect(formatDuration(3_729_000)).toBe('1:02:09')
    expect(formatGb(3072)).toBe('3 GB')
    expect(formatGb(2560)).toBe('2.5 GB')
    expect(formatWhen(0, 120_000)).toBe('2 min ago')
    expect([pingTone(30), pingTone(100), pingTone(400)]).toEqual(['good', 'caution', 'bad'])
  })
})

describe('memory', () => {
  it('recommends by total memory', () => {
    expect([8192, 16384, 4096].map(recommendMemory)).toEqual([3072, 4096, 2048])
    expect(recommendMemory(3072)).toBe(1024)
  })
  it('keeps the slider within what the computer has', () => {
    expect(memoryBounds(8192)).toEqual({ min: 1024, max: 6144 })
    expect(memoryBounds(65536).max).toBe(16384)
    expect(memoryMarks(16384)).toEqual([1024, 4096, 8192, 12288])
  })
  it('warns about too much', () => {
    expect(memoryAdvice(6144, 8192).tone).toBe('caution')
    expect(memoryAdvice(4096, 16384).text).toBe('Recommended for this computer')
  })
})

describe('release notes', () => {
  it('never produces a link that could run code', () => {
    expect(safeUrl('javascript:alert(1)')).toBeNull()
    expect(safeUrl('data:text/html,x')).toBeNull()
    expect(parseInline('[x](javascript:alert)')).toEqual([{ type: 'text', text: 'x' }])
  })
  it('keeps HTML as plain text', () => {
    const [block] = parseMarkdown('<img src=x onerror=alert(1)>')
    expect(block).toEqual({ type: 'paragraph', content: [{ type: 'text', text: '<img src=x onerror=alert(1)>' }] })
  })
  it('reads headings, lists, code and emphasis', () => {
    const blocks = parseMarkdown('## New\n\n- **Fast** menus\n  and more\n- `x`\n\n```\n<b>\n```')
    expect(blocks.map((b) => b.type)).toEqual(['heading', 'list', 'code'])
    expect(blocks[1]).toMatchObject({ items: [[{ type: 'strong', text: 'Fast' }, { text: ' menus and more' }], [{ type: 'code' }]] })
  })
})

describe('sign-in problems', () => {
  it('offers no retry when retrying cannot help', () => {
    const error = { code: 'auth-not-configured', title: 'T', detail: 'D' }
    expect(signInProblem(error).retry).toBeNull()
    expect(signInProblem({ ...error, code: 'auth-no-game' }).link?.label).toBe('Get Minecraft')
    expect(signInProblem({ ...error, code: 'never-heard-of' }).retry).toBe('Try again')
    expect(signInProblem({ ...error, code: 'never-heard-of' }).link?.url).toBe(DISCORD_URL)
  })
})

describe('mods and logs', () => {
  const mod = (id: string, kind: Mod['kind']): Mod => ({
    id, kind, name: id, description: '', version: '1', enabled: true, required: false, author: 'a', license: 'MIT', url: null,
  })
  it('groups in order and keeps the empty group for your mods', () => {
    const list = [mod('lib', 'library'), mod('sodium', 'performance')]
    expect(groupMods(list).map((g) => g.kind)).toEqual(['performance', 'user', 'library'])
    expect(groupMods(list, 'sod').map((g) => g.kind)).toEqual(['performance'])
  })
  it('accepts only jars', () => expect(jarsOnly(['a.JAR', 'b.zip'])).toEqual(['a.JAR']))
  it('caps and filters the log', () => {
    const line = (level: 'info' | 'warn' | 'error') => ({ level, text: level })
    expect(appendLog(Array(LOG_LIMIT).fill(line('info')), [line('error')])).toHaveLength(LOG_LIMIT)
    const all = [line('info'), line('warn'), line('error')]
    expect(filterLog(all, 'warn')).toHaveLength(2)
    expect(filterLog(all, 'error')).toHaveLength(1)
  })
})

describe('browsing', () => {
  const project = (id: string, standing: Project['standing'] = 'new'): Project => ({
    id, slug: id, name: id, description: '', author: 'a', downloads: 1, icon: null, url: '', standing,
  })
  it('shortens counts', () =>
    expect([1_559_649, 84_210, 9_950, 640].map(formatDownloads)).toEqual(['1.6M', '84K', '9.9K', '640']))
  it('keeps one of each when pages overlap', () =>
    expect(joined([project('a'), project('b')], [project('b'), project('c')]).map((p) => p.id)).toEqual(['a', 'b', 'c']))
  it('names our own feature only before a mod is added', () => {
    expect(builtIn('mod', project('polyblur'))).toBe('Motion blur')
    expect(builtIn('mod', project('polyblur', 'installed'))).toBeUndefined()
    expect(builtIn('resourcepack', project('polyblur'))).toBeUndefined()
  })
  it('names features the way the game does', () => {
    const source = readdirSync('../mod/src/main/java', { recursive: true, encoding: 'utf8' }).filter((f) => f.endsWith('.java'))
    const code = source.map((f) => readFileSync(`../mod/src/main/java/${f}`, 'utf8')).join('')
    for (const name of new Set(Object.values(BUILT_IN))) expect(code).toMatch(new RegExp(`super\\("[a-z-]+", "${name}"`))
  })
})
