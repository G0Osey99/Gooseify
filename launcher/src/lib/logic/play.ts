import type { Account, GameState } from '../ipc'
import { formatBytes, formatDuration } from './format'

export type PlayAction = 'play' | 'signin' | 'stop' | 'repair' | 'logs' | 'settings'
export type PlayTone = 'accent' | 'good' | 'bad' | 'caution'
export type PlayKind =
  | 'signed-out' | 'expired' | 'install' | 'ready' | 'update'
  | 'checking' | 'downloading' | 'launching' | 'running' | 'failed'

export interface PlayButton {
  label: string
  action: PlayAction
}

export interface PlayView {
  kind: PlayKind
  tone: PlayTone
  title: string
  detail: string
  primary: PlayButton | null
  secondary: PlayButton[]
  /** Set while something is being worked on; value is null when its length isn't known. */
  progress: { value: number | null; text: string } | null
}

export interface PlayInput {
  game: GameState
  account: Account | undefined
  autoUpdate: boolean
  now: number
}

type Extra = Partial<Pick<PlayView, 'primary' | 'secondary' | 'progress'>>

function view(kind: PlayKind, tone: PlayTone, title: string, detail: string, extra: Extra = {}): PlayView {
  return { kind, tone, title, detail, primary: null, secondary: [], progress: null, ...extra }
}

const cancel: PlayButton = { label: 'Cancel', action: 'stop' }

function downloading(game: GameState): PlayView {
  const { done = 0, total = 0 } = game
  const value = total > 0 ? Math.min(1, done / total) : null
  const text = total > 0 ? `${formatBytes(done)} of ${formatBytes(total)}` : formatBytes(done)
  const percent = value === null ? '' : ` ${Math.floor(value * 100)}%`
  return view('downloading', 'accent', `Downloading${percent}`, game.step ?? 'Getting files', {
    progress: { value, text },
    secondary: [cancel],
  })
}

function working(kind: 'checking' | 'launching', game: GameState): PlayView {
  const title = kind === 'checking' ? 'Checking' : 'Starting the game'
  const detail = game.step ?? (kind === 'checking' ? 'Looking for updates' : 'This takes a few seconds')
  return view(kind, 'accent', title, detail, {
    progress: { value: null, text: '' },
    secondary: [cancel],
  })
}

function running(game: GameState, now: number): PlayView {
  const time = formatDuration(now - (game.startedAt ?? now))
  return view('running', 'good', 'Playing', `The game has been open for ${time}`, {
    secondary: [{ label: 'Stop', action: 'stop' }, { label: 'Show log', action: 'logs' }],
  })
}

const RETRY: PlayButton = { label: 'Try again', action: 'play' }
const LOG: PlayButton = { label: 'Show log', action: 'logs' }
const REPAIR: PlayButton = { label: 'Repair files', action: 'repair' }

/** What to offer after each kind of failure. */
function recovery(code: string): { primary: PlayButton; secondary: PlayButton[] } {
  if (code === 'auth-expired') return { primary: { label: 'Sign in again', action: 'signin' }, secondary: [] }
  if (code === 'java') return { primary: RETRY, secondary: [{ label: 'Check settings', action: 'settings' }, REPAIR] }
  if (code === 'crash') return { primary: RETRY, secondary: [LOG, REPAIR] }
  if (code === 'download' || code === 'offline' || code === 'busy') return { primary: RETRY, secondary: [] }
  if (code === 'disk') return { primary: RETRY, secondary: [REPAIR] }
  return { primary: RETRY, secondary: [LOG, REPAIR] }
}

function failed(game: GameState): PlayView {
  const error = game.error ?? { code: 'unknown', title: 'The game did not start', detail: 'Try again' }
  return view('failed', 'bad', error.title, error.detail, recovery(error.code))
}

function idle({ game, account, autoUpdate }: PlayInput): PlayView {
  const { installedVersion: have, latestVersion: latest } = game
  if (!account) {
    return view('signed-out', 'accent', 'Sign in to play', 'Use the Microsoft account that owns Minecraft', {
      primary: { label: 'Sign in', action: 'signin' },
    })
  }
  if (account.expired) {
    return view('expired', 'caution', 'Sign in again', `The saved sign-in for ${account.name} stopped working`, {
      primary: { label: 'Sign in', action: 'signin' },
    })
  }
  if (have === null) {
    return view('install', 'accent', 'Not installed yet', 'Downloads the game, Java and the mods, then starts', {
      primary: { label: 'Install and play', action: 'play' },
    })
  }
  if (latest !== null && latest !== have) return update(latest, autoUpdate)
  return view('ready', 'accent', 'Ready', `Signed in as ${account.name}`, {
    primary: { label: 'Play', action: 'play' },
  })
}

function update(latest: string, autoUpdate: boolean): PlayView {
  const detail = autoUpdate ? 'It installs before the game starts' : 'Automatic updates are off'
  return view('update', 'caution', `Version ${latest} is out`, detail, {
    primary: { label: autoUpdate ? 'Update and play' : 'Play', action: 'play' },
  })
}

export function playView(input: PlayInput): PlayView {
  const { game } = input
  if (game.phase === 'downloading') return downloading(game)
  if (game.phase === 'checking' || game.phase === 'launching') return working(game.phase, game)
  if (game.phase === 'running') return running(game, input.now)
  if (game.phase === 'failed') return failed(game)
  return idle(input)
}

/** A failure about the account is over once there is a new sign-in. */
export const afterSignIn = (game: GameState): GameState =>
  game.phase === 'failed' && game.error?.code.startsWith('auth-') ? { ...game, phase: 'idle', error: undefined } : game

export const isBusy = (game: GameState): boolean => game.phase !== 'idle' && game.phase !== 'failed'
