import type { Account, AppError, Look, Outfit } from '../ipc'
import type { Loadable } from '../store.svelte'

/** What keeps the player from changing how they look, and the one thing that helps. */
export interface Obstacle {
  tone: 'accent' | 'caution' | 'bad'
  title: string
  detail: string
  action: 'signin' | 'retry' | null
}

const AGAIN = 'You can still look through your skins and add more'

export function obstacle(account: Account | undefined, look: Loadable<Look>): Obstacle | null {
  if (!account) {
    return { tone: 'accent', title: 'Sign in to change your skin', detail: `Use the Microsoft account that owns Minecraft. ${AGAIN}`, action: 'signin' }
  }
  if (account.expired) {
    return { tone: 'caution', title: 'Sign in again', detail: `The saved sign-in for ${account.name} stopped working. ${AGAIN}`, action: 'signin' }
  }
  if (look.state !== 'failed') return null
  const { code, title, detail }: AppError = look.error
  if (code === 'auth-offline') return { tone: 'caution', title, detail, action: null }
  return { tone: code === 'too-many' ? 'caution' : 'bad', title, detail, action: code === 'auth-expired' ? 'signin' : 'retry' }
}

/** Who sees a change, and when. */
export function seenBy(playing: boolean): string {
  const others = 'Others see it the next time you join a server'
  return playing ? `${others}. Restart the game to see it yourself` : others
}

/** What to say under "Wearing Knight". */
export function afterwards({ kept }: Pick<Outfit, 'kept'>, playing: boolean): string {
  return kept ? `The one before is saved as ${kept}. ${seenBy(playing)}` : seenBy(playing)
}
