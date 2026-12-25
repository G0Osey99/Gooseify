<script lang="ts">
  import Goose from './Goose.svelte'
  import House from '@lucide/svelte/icons/house'
  import Palette from '@lucide/svelte/icons/palette'
  import Puzzle from '@lucide/svelte/icons/puzzle'
  import Settings from '@lucide/svelte/icons/settings'
  import Shirt from '@lucide/svelte/icons/shirt'
  import Download from '@lucide/svelte/icons/download'
  import MessageCircle from '@lucide/svelte/icons/message-circle'
  import { useStore } from '../lib/context'
  import { DISCORD_URL } from '../lib/credits'
  import type { Page } from '../lib/store.svelte'
  import AccountMenu from './AccountMenu.svelte'

  const store = useStore()
  const pages: { id: Page; label: string; icon: typeof House }[] = [
    { id: 'home', label: 'Home', icon: House },
    { id: 'mods', label: 'Mods', icon: Puzzle },
    { id: 'packs', label: 'Resource packs', icon: Palette },
    { id: 'skins', label: 'Skins', icon: Shirt },
    { id: 'settings', label: 'Settings', icon: Settings },
  ]
</script>

<div class="sidebar">
  <div class="top" data-tauri-drag-region></div>
  <div class="brand">
    <Goose size={24} strokeWidth={1.75} />
    <span>Gooseify</span>
  </div>
  <nav aria-label="Pages">
    {#each pages as page (page.id)}
      <button type="button" aria-current={store.page === page.id ? 'page' : undefined} onclick={() => (store.page = page.id)}>
        <page.icon size={16} aria-hidden="true" />
        {page.label}
      </button>
    {/each}
  </nav>
  <div class="bottom">
    {#if store.update}
      <button type="button" class="update" onclick={() => store.openSettings('updates')}>
        <Download size={16} aria-hidden="true" />
        Update available
      </button>
    {/if}
    <button type="button" onclick={() => store.openUrl(DISCORD_URL)}>
      <MessageCircle size={16} aria-hidden="true" />
      Help on Discord
    </button>
    <AccountMenu />
  </div>
</div>

<style>
  .sidebar { display: flex; flex-direction: column; min-height: 0; padding: 0 8px 8px; background: var(--sidebar); border-right: 1px solid var(--hairline); }
  .top { flex: none; height: 16px; margin: 0 -8px; }
  :global([data-os='macos']) .top { height: 48px; }
  .brand { display: flex; align-items: center; gap: 10px; padding: 0 10px 20px; font-size: 18px; font-weight: 600; letter-spacing: -0.01em; }
  nav { display: grid; gap: 2px; }
  button { display: flex; align-items: center; gap: 10px; height: 36px; padding: 0 10px; border: 1px solid transparent; border-radius: var(--radius); background: transparent; color: var(--soft); text-align: left; cursor: pointer; transition: background-color var(--fast), color var(--fast); }
  button :global(svg) { color: var(--muted); }
  button:hover { background: var(--card); color: var(--text); }
  button[aria-current] { background: var(--raised); border-color: var(--hairline); color: var(--text); }
  button[aria-current] :global(svg) { color: var(--accent); }
  .bottom { display: grid; gap: 8px; margin-top: auto; }
  .update :global(svg) { color: var(--caution); }
</style>
