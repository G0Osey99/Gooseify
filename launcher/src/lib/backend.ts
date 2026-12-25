import { invoke, isTauri } from '@tauri-apps/api/core'
import { listen } from '@tauri-apps/api/event'
import type { AppError, Commands, Events, ProjectKind } from './ipc'

/** What a player can add from a file. */
export type FileKind = ProjectKind | 'skin'

const FILES: Record<FileKind, { name: string; extensions: string[] }> = {
  mod: { name: 'Mods', extensions: ['jar'] },
  resourcepack: { name: 'Resource packs', extensions: ['zip'] },
  skin: { name: 'Skins', extensions: ['png'] },
}

type Args<K extends keyof Commands> = Parameters<Commands[K]>

/** Everything the interface asks of its surroundings, so tests and the browser can stand in for Tauri. */
export interface Backend {
  call<K extends keyof Commands>(command: K, ...args: Args<K>): Promise<ReturnType<Commands[K]>>
  on<K extends keyof Events>(event: K, handler: (payload: Events[K]) => void): Promise<() => void>
  /** The system's file picker, limited to one kind of file. Empty when cancelled. */
  pick(kind: FileKind): Promise<string[]>
  /** Files dragged onto the window. `over` is true while they hover. */
  onFileDrop(drop: (paths: string[]) => void, over: (over: boolean) => void): Promise<() => void>
  window: { minimize(): Promise<void>; close(): Promise<void> }
}

export const tauriBackend: Backend = {
  call: (command, ...args) => invoke(command, args[0] as Record<string, unknown> | undefined),
  on: (event, handler) => listen(event, (e) => handler(e.payload as never)),
  async pick(kind) {
    const { open } = await import('@tauri-apps/plugin-dialog')
    const picked = await open({ multiple: true, filters: [FILES[kind]] })
    return picked === null ? [] : [picked].flat()
  },
  async onFileDrop(drop, over) {
    const { getCurrentWebview } = await import('@tauri-apps/api/webview')
    return getCurrentWebview().onDragDropEvent(({ payload }) => {
      over(payload.type === 'enter' || payload.type === 'over')
      if (payload.type === 'drop') drop(payload.paths)
    })
  },
  window: {
    minimize: async () => (await import('@tauri-apps/api/window')).getCurrentWindow().minimize(),
    close: async () => (await import('@tauri-apps/api/window')).getCurrentWindow().close(),
  },
}

/** The mock is only ever loaded by the dev server; a production build drops the import. */
export async function createBackend(): Promise<Backend> {
  if (import.meta.env.DEV && !isTauri()) {
    const { createMock } = await import('./mock')
    return createMock(new URLSearchParams(location.search))
  }
  return tauriBackend
}

export function toAppError(error: unknown): AppError {
  if (typeof error === 'object' && error !== null && 'code' in error && 'title' in error) {
    return error as AppError
  }
  return { code: 'unknown', title: 'Something went wrong', detail: String(error) }
}
