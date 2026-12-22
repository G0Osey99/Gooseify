<script lang="ts">
  import { useStore } from '../lib/context'
  import type { SettingsSection } from '../lib/store.svelte'
  import About from './settings/About.svelte'
  import Advanced from './settings/Advanced.svelte'
  import Game from './settings/Game.svelte'
  import Import from './settings/Import.svelte'
  import Updates from './settings/Updates.svelte'

  const store = useStore()
  const sections: { id: SettingsSection; label: string }[] = [
    { id: 'game', label: 'Game' },
    { id: 'updates', label: 'Updates' },
    { id: 'import', label: 'Import' },
    { id: 'advanced', label: 'Advanced' },
    { id: 'about', label: 'About' },
  ]
  const views = { game: Game, updates: Updates, import: Import, advanced: Advanced, about: About }
  const View = $derived(views[store.section])
</script>

<div class="settings">
  <header>
    <h1>Settings</h1>
    <nav aria-label="Settings sections">
      {#each sections as section (section.id)}
        <button type="button" aria-current={store.section === section.id ? 'true' : undefined} onclick={() => (store.section = section.id)}>
          {section.label}
        </button>
      {/each}
    </nav>
  </header>
  {#if store.settings}<View />{/if}
</div>

<style>
  .settings { display: grid; grid-template-columns: minmax(0, 1fr); gap: 24px; max-width: 800px; margin-inline: auto; }
  header { display: grid; gap: 12px; }
  nav { display: flex; gap: 2px; margin-left: -12px; border-bottom: 0; }
  button { height: 32px; padding: 0 12px; border: 0; border-radius: var(--radius); background: transparent; color: var(--soft); cursor: pointer; }
  button:hover { color: var(--text); background: var(--card); }
  button[aria-current] { background: var(--raised); color: var(--text); }
</style>
