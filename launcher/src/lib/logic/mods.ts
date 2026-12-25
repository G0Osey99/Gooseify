import type { Mod, ModKind } from '../ipc'

export interface ModGroup {
  kind: ModKind
  title: string
  mods: Mod[]
}

const TITLES: [ModKind, string][] = [
  ['gooseify', 'Gooseify'],
  ['performance', 'Speed'],
  ['user', 'Your mods'],
  ['library', 'Libraries'],
]

/** A search field earns its place once the list no longer fits at a glance. */
export const SEARCH_FROM = 8

function matches(mod: Mod, query: string): boolean {
  return [mod.name, mod.description, mod.author].some((field) => field.toLowerCase().includes(query))
}

/** Groups in a fixed order. "Your mods" stays when empty, unless a search is on. */
export function groupMods(mods: Mod[], query = ''): ModGroup[] {
  const needle = query.trim().toLowerCase()
  const found = needle ? mods.filter((mod) => matches(mod, needle)) : mods
  return TITLES.map(([kind, title]) => ({ kind, title, mods: found.filter((m) => m.kind === kind) })).filter(
    (group) => group.mods.length > 0 || (group.kind === 'user' && !needle),
  )
}

const ending = (end: string) => (paths: string[]) => paths.filter((p) => p.toLowerCase().endsWith(end))

export const jarsOnly = ending('.jar')
export const zipsOnly = ending('.zip')
export const pngsOnly = ending('.png')

/** OneConfig's menu has the same key as ours, and ours wins. */
export const sharesOurKey = (mods: Mod[]): boolean => mods.some((m) => m.enabled && m.name === 'OneConfig')
