import type { Project, ProjectKind } from '../ipc'
import type { View } from '../store.svelte'

export const VIEWS: { value: View; label: string }[] = [
  { value: 'installed', label: 'Installed' },
  { value: 'browse', label: 'Browse' },
]

/** Modrinth's own categories that sort 1.8.9 packs usefully. */
export const CATEGORIES: { value: string; label: string }[] = [
  { value: '', label: 'All packs' },
  { value: 'combat', label: 'PvP' },
  { value: '16x', label: '16x' },
  { value: '32x', label: '32x' },
  { value: '64x', label: '64x' },
  { value: '128x', label: '128x' },
  { value: 'gui', label: 'Interface' },
  { value: 'vanilla-like', label: 'Close to vanilla' },
  { value: 'realistic', label: 'Realistic' },
]

/** Mods on Modrinth, by short name, that do what a feature in the game's menu does. */
export const BUILT_IN: Record<string, string> = {
  polysprint: 'Toggle sprint', 'simple-auto-sprint': 'Toggle sprint',
  polynametag: 'Nametags', perspectivenametag: 'Nametags',
  animations: 'Old animations', oldanimations: 'Old animations', oam: 'Old animations',
  hitbox: 'Hitboxes', polyblur: 'Motion blur', damagetint: 'Hit colour',
  crosshair: 'Crosshair', crosshairtweaks: 'Crosshair', entitycrosshair: 'Crosshair',
  polytime: 'Time changer', polyweather: 'Weather', polyzoom: 'Zoom', 'freelook-oneconfig': 'Freelook',
  'custom-block-highlight': 'Block outline', bettergamma: 'Fullbright',
  chattweaks: 'Chat', overflowparticles: 'Particles', fovchanger: 'FOV', glintcolorizer: 'Glint colour',
  'legacy-betterhurtcam': 'Hurt camera', 'stream-hider': 'Nick hider', legacytooltipscroll: 'Scrollable tooltips',
}

export const builtIn = (kind: ProjectKind, project: Project): string | undefined =>
  kind === 'mod' && project.standing === 'new' ? BUILT_IN[project.slug] : undefined

/** 1,559,649 is "1.6M". */
export function formatDownloads(count: number): string {
  const [value, unit] = count >= 1e6 ? [count / 1e6, 'M'] : count >= 1e3 ? [count / 1e3, 'K'] : [count, '']
  return `${value < 10 && unit ? value.toFixed(1).replace('.0', '') : Math.floor(value)}${unit}`
}

/** Two pages can overlap when the order changes between them. */
export function joined(before: Project[], next: Project[]): Project[] {
  const known = new Set(before.map((p) => p.id))
  return [...before, ...next.filter((p) => !known.has(p.id))]
}
