/** What the launcher itself is built from. Game mods list their own licences from the channel. */
export const CREDITS = [
  { name: 'Inter', license: 'OFL-1.1', url: 'https://github.com/rsms/inter' },
  { name: 'Lucide', license: 'ISC', url: 'https://github.com/lucide-icons/lucide' },
  { name: 'Svelte', license: 'MIT', url: 'https://github.com/sveltejs/svelte' },
  { name: 'Tauri', license: 'MIT or Apache-2.0', url: 'https://github.com/tauri-apps/tauri' },
]

export const REPO_URL = 'https://github.com/G0Osey99/Gooseify'
/** The same file is in the app itself. tools/licences.mjs writes it. */
export const LICENCES_URL = `${REPO_URL}/blob/main/launcher/src-tauri/THIRD-PARTY.txt`
/** Where players help each other. Reporting on GitHub needs an account there. */
export const DISCORD_URL = 'https://discord.gg/GMqtfcDnms'
