<script lang="ts">
  import Plus from '@lucide/svelte/icons/plus'
  import Search from '@lucide/svelte/icons/search'
  import ChevronRight from '@lucide/svelte/icons/chevron-right'
  import { useStore } from '../lib/context'
  import { VIEWS } from '../lib/logic/browse'
  import { groupMods, SEARCH_FROM, sharesOurKey } from '../lib/logic/mods'
  import Segmented from '../ui/Segmented.svelte'
  import Browse from './Browse.svelte'
  import ModRow from './ModRow.svelte'

  const store = useStore()
  let query = $state('')
  const groups = $derived(groupMods(store.mods, query))
  const total = $derived(store.mods.length)
</script>

<div class="mods">
  <header>
    <div>
      <h1>Mods</h1>
      <p class="desc">HUDs, PvP and other features are set in the game. Press <kbd>Right Shift</kbd></p>
    </div>
    <button type="button" class="btn" onclick={() => store.choose('mod')}><Plus size={16} aria-hidden="true" />Add a file</button>
  </header>
  <Segmented legend="Which mods" value={store.views.mod} options={VIEWS} onchange={(view) => (store.views.mod = view)} />

  {#if store.views.mod === 'browse'}
    <Browse kind="mod" />
  {:else}
    {#if total >= SEARCH_FROM}
      <label class="search">
        <Search size={16} aria-hidden="true" />
        <span class="sr-only">Search mods</span>
        <input type="search" class="field" placeholder="Search mods" bind:value={query} onkeydown={(e) => e.key === 'Escape' && (query = '')} />
      </label>
    {/if}

    {#each groups as group (group.kind)}
      {#if group.kind === 'library'}
        <details class="section" open={query !== ''}>
          <summary><ChevronRight size={16} aria-hidden="true" />{group.title} <span class="muted">{group.mods.length}</span></summary>
          <ul class="group">{#each group.mods as mod (mod.id)}<ModRow {mod} />{/each}</ul>
        </details>
      {:else}
        <section class="section">
          <h2>{group.title}</h2>
          {#if group.mods.length > 0}
            <ul class="group">{#each group.mods as mod (mod.id)}<ModRow {mod} />{/each}</ul>
            {#if group.kind === 'user' && sharesOurKey(group.mods)}
              <p class="desc">OneConfig, where some of these mods keep their settings, also opens with Right Shift. To reach it, give Gooseify's menu another key in the game, under Settings</p>
            {/if}
          {:else}
            <p class="empty desc">Look for more under Browse, or add a .jar made for Ornithe on 1.8.9</p>
          {/if}
        </section>
      {/if}
    {/each}

    {#if groups.length === 0}
      <p class="empty desc" role="status">{total === 0 ? 'Mods appear here after the first install' : `No mod matches “${query}”`}</p>
    {/if}
  {/if}
</div>

<style>
  .mods { display: grid; grid-template-columns: minmax(0, 1fr); gap: 24px; max-width: 800px; margin-inline: auto; }
  header { display: flex; align-items: flex-start; justify-content: space-between; flex-wrap: wrap; gap: 12px; }
  header p { margin-top: 4px; }
  .search { position: relative; display: block; }
  .search :global(svg) { position: absolute; left: 12px; top: 8px; color: var(--muted); }
  .search input { width: 100%; padding-left: 36px; }
  summary { display: flex; align-items: center; gap: 4px; width: fit-content; margin-left: -2px; color: var(--soft); cursor: pointer; list-style: none; }
  summary::-webkit-details-marker { display: none; }
  summary span { margin-left: 4px; }
  summary :global(svg) { color: var(--muted); transition: rotate var(--fast); }
  details[open] summary :global(svg) { rotate: 90deg; }
  details ul { margin-top: 8px; }
  .empty { padding: 16px; border: 1px dashed var(--hairline-strong); border-radius: var(--radius-panel); }
</style>
