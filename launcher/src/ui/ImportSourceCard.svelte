<script lang="ts">
  import { useStore } from '../lib/context'
  import type { ImportChoice, ImportSource } from '../lib/ipc'

  let { source, onimported }: { source: ImportSource; onimported?: () => void } = $props()
  const store = useStore()
  let choice = $derived<ImportChoice>({ options: source.options, servers: source.servers, resourcePacks: source.resourcePacks > 0 })
  let state = $state<'idle' | 'working' | 'done'>('idle')
  const none = $derived(!choice.options && !choice.servers && !choice.resourcePacks)

  const parts = $derived(
    [
      { key: 'options' as const, label: 'Game settings and keys', on: source.options },
      { key: 'servers' as const, label: 'Server list', on: source.servers },
      { key: 'resourcePacks' as const, label: `Resource packs (${source.resourcePacks})`, on: source.resourcePacks > 0 },
    ].filter((part) => part.on),
  )

  async function bring() {
    state = 'working'
    const ok = await store.importFrom({ id: source.id, choice })
    state = ok ? 'done' : 'idle'
    if (ok) onimported?.()
  }
</script>

<fieldset disabled={state === 'working'}>
  <legend>{source.name}</legend>
  {#each parts as part (part.key)}
    <label>
      <input type="checkbox" checked={choice[part.key]} onchange={(e) => (choice = { ...choice, [part.key]: e.currentTarget.checked })} />
      {part.label}
    </label>
  {/each}
  <div class="foot">
    <button type="button" class="btn" disabled={none} onclick={bring}>{state === 'working' ? 'Importing' : 'Import'}</button>
    <p class="desc" role="status">{state === 'done' ? 'Imported' : ''}</p>
  </div>
</fieldset>

<style>
  fieldset { min-width: 0; margin: 0; padding: 12px 16px; border: 0; }
  legend { float: left; width: 100%; margin-bottom: 8px; padding: 0; font-weight: 600; }
  legend + * { clear: both; }
  label { display: flex; align-items: center; gap: 8px; width: fit-content; min-height: 28px; cursor: pointer; }
  input { width: 16px; height: 16px; margin: 0; accent-color: var(--accent); }
  .foot { display: flex; align-items: center; gap: 12px; margin-top: 8px; }
</style>
