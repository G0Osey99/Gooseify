import { DISCORD_URL, REPO_URL } from '../credits'
import type { AppError } from '../ipc'

export interface SignInProblem {
  title: string
  detail: string
  /** The main way forward; null when nothing here can fix it. */
  retry: string | null
  link: { label: string; url: string } | null
}

const STORE_URL = 'https://www.minecraft.net/store/minecraft-java-bedrock-edition-pc'

type Shape = Pick<SignInProblem, 'retry' | 'link'>

const SHAPES: Record<string, Shape> = {
  offline: { retry: 'Try again', link: null },
  'auth-cancelled': { retry: 'Open sign-in', link: null },
  'auth-no-game': { retry: 'Use another account', link: { label: 'Get Minecraft', url: STORE_URL } },
  'auth-not-configured': { retry: null, link: { label: 'Project page', url: `${REPO_URL}/issues` } },
  'auth-expired': { retry: 'Sign in again', link: null },
  download: { retry: 'Try again', link: null },
  disk: { retry: 'Try again', link: null },
  java: { retry: 'Try again', link: null },
  crash: { retry: 'Try again', link: null },
  busy: { retry: null, link: null },
  unknown: { retry: 'Try again', link: { label: 'Get help on Discord', url: DISCORD_URL } },
}

export function signInProblem(error: AppError): SignInProblem {
  const shape = SHAPES[error.code] ?? SHAPES.unknown!
  return { title: error.title, detail: error.detail, ...shape }
}
