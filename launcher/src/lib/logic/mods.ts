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

export const jarsOnly = (paths: string[]): string[] => paths.filter((p) => p.toLowerCase().endsWith('.jar'))
