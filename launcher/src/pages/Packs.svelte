<script lang="ts">
  import Folder from '@lucide/svelte/icons/folder-open'
  import Plus from '@lucide/svelte/icons/plus'
  import Trash from '@lucide/svelte/icons/trash-2'
  import { useStore } from '../lib/context'
  import { VIEWS } from '../lib/logic/browse'
  import { isBusy } from '../lib/logic/play'
  import Picture from '../ui/Picture.svelte'
  import Segmented from '../ui/Segmented.svelte'
  import Switch from '../ui/Switch.svelte'
  import Browse from './Browse.svelte'

  const store = useStore()
  const playing = $derived(isBusy(store.game))
</script>

<div class="packs">
  <header>
    <div>
      <h1>Resource packs</h1>
      <p class="desc">{playing ? 'While the game is open, switch packs in it under Options, Resource Packs' : 'The ones you switch on here are on when the game starts'}</p>
    </div>
    <div class="buttons">
      <button type="button" class="btn icon" aria-label="Open the folder" title="Open the folder" onclick={() => store.openFolder('resourcepacks')}>
        <Folder size={16} aria-hidden="true" />
      </button>
      <button type="button" class="btn" onclick={() => store.choose('resourcepack')}><Plus size={16} aria-hidden="true" />Add a file</button>
    </div>
  </header>
  <Segmented legend="Which packs" value={store.views.resourcepack} options={VIEWS} onchange={(view) => (store.views.resourcepack = view)} />

  {#if store.views.resourcepack === 'browse'}
    <Browse kind="resourcepack" />
  {:else if store.packs.length === 0}
    <p class="empty desc">Look for some under Browse, or add a .zip</p>
  {:else}
    <ul class="group">
      {#each store.packs as pack (pack.id)}
        <li class={{ off: !pack.enabled }}>
          <Picture src={pack.icon} name={pack.name} />
          <div class="text">
            <p class="name">{pack.name}</p>
            {#if pack.description}<p class="desc">{pack.description}</p>{/if}
          </div>
          <button type="button" class="btn icon" aria-label="Remove {pack.name}" title="Remove" onclick={() => store.removePack(pack)}>
            <Trash size={16} aria-hidden="true" />
          </button>
          <Switch label={pack.name} checked={pack.enabled} disabled={playing} onchange={(on) => store.togglePack(pack.id, on)} />
        </li>
      {/each}
    </ul>
  {/if}
</div>

<style>
  .packs { display: grid; grid-template-columns: minmax(0, 1fr); gap: 24px; max-width: 800px; margin-inline: auto; }
  header { display: flex; align-items: flex-start; justify-content: space-between; flex-wrap: wrap; gap: 12px; }
  header p { margin-top: 4px; }
  .buttons { display: flex; gap: 4px; }
  li { display: flex; align-items: center; gap: 16px; padding: 12px 16px; }
  .text { flex: 1; min-width: 0; overflow-wrap: anywhere; }
  .name { font-weight: 600; }
  .off .name { color: var(--muted); }
  .empty { padding: 16px; border: 1px dashed var(--hairline-strong); border-radius: var(--radius-panel); }
</style>
