import { readdirSync, readFileSync } from 'node:fs'

const ROOT = new URL('../../mod/src/main/java/dev/gooseify/client/', import.meta.url)
const FOLDERS = ['module/hud/', 'module/pvp/', 'hypixel/', 'replay/']
export const CATEGORIES = ['HUD', 'PvP', 'Visual', 'Hypixel', 'Utility']

/** Every mod in the client, read from its source and in the menu's order, so the site can't list one that isn't there. */
export function modules() {
  const text = Object.fromEntries(FOLDERS.flatMap((f) => readdirSync(new URL(f, ROOT)).filter((n) => n.endsWith('.java')).map((n) => [f + n, readFileSync(new URL(f + n, ROOT), 'utf8')])))
  const found = []
  for (const list of ['module/hud/HudMods.java', 'module/pvp/PvpMods.java', 'hypixel/HypixelMods.java', 'replay/Replays.java']) {
    const folder = list.slice(0, list.lastIndexOf('/') + 1)
    for (const [, name] of text[list].matchAll(/static final \w+ [A-Z_]+ = (?:(?:Modules\.)?add\()?new (\w+)\(/g)) {
      const own = text[`${folder}${name}.java`] ?? text[list].slice(text[list].indexOf(`class ${name} extends`))
      const call = own.match(/super\("([a-z-]+)", "([^"]+)", "([^"]*)", Icons\.(\w+), (?:Category\.(\w+), )?(true|false)/)
      if (!call) throw new Error(`Can't read the mod ${name}`)
      const [, id, title, about, icon, category = 'HYPIXEL', on] = call
      found.push({ id, title, about, icon: icon.toLowerCase().replaceAll('_', '-'), category: CATEGORIES.find((c) => c.toUpperCase() === category), on: on === 'true' })
    }
  }
  // The client leaves this one out until its Discord application exists.
  const discord = /^discord_app_id=\d/m.test(readFileSync(new URL('../../mod/gradle.properties', import.meta.url), 'utf8'))
  return CATEGORIES.flatMap((c) => found.filter((m) => m.category === c && (discord || m.id !== 'discord-status')))
}
