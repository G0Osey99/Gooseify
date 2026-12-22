<script lang="ts">
  import ExternalLink from '@lucide/svelte/icons/external-link'
  import Trash from '@lucide/svelte/icons/trash-2'
  import { useStore } from '../lib/context'
  import type { Mod } from '../lib/ipc'
  import Switch from '../ui/Switch.svelte'

  let { mod }: { mod: Mod } = $props()
  const store = useStore()
</script>

<li class={{ off: !mod.enabled }}>
  <div class="text">
    <p class="name"><span>{mod.name}</span> <span class="desc">{mod.version}</span></p>
    {#if mod.description}<p class="desc about">{mod.description}</p>{/if}
    <p class="desc muted">{[mod.author, mod.license].filter(Boolean).join(' · ')}</p>
  </div>
  <div class="actions">
    {#if mod.url}
      <button type="button" class="btn icon" aria-label="Open the page for {mod.name}" title="Open its page" onclick={() => store.openUrl(mod.url!)}>
        <ExternalLink size={16} aria-hidden="true" />
      </button>
    {/if}
    {#if mod.kind === 'user'}
      <button type="button" class="btn icon" aria-label="Remove {mod.name}" title="Remove" onclick={() => store.removeMod(mod)}>
        <Trash size={16} aria-hidden="true" />
      </button>
    {/if}
    <div class="toggle">
      {#if mod.required}
        <span class="desc muted">Required</span>
      {:else}
        <Switch label={mod.name} checked={mod.enabled} onchange={(on) => store.toggleMod(mod.id, on)} />
      {/if}
    </div>
  </div>
</li>

<style>
  li { display: flex; align-items: center; gap: 16px; padding: 12px 16px; }
  .text { flex: 1; min-width: 0; overflow-wrap: anywhere; }
  .name > span:first-child { font-weight: 600; margin-right: 4px; }
  .about { margin-top: 2px; }
  .off .name > span:first-child, .off .about { color: var(--muted); }
  .actions { display: flex; align-items: center; gap: 4px; }
  .toggle { display: flex; justify-content: flex-end; width: 64px; }
</style>
