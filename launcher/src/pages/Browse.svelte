<script lang="ts">
  import Search from '@lucide/svelte/icons/search'
  import { untrack } from 'svelte'
  import { useStore } from '../lib/context'
  import type { AppError, Project, ProjectKind } from '../lib/ipc'
  import { CATEGORIES, joined } from '../lib/logic/browse'
  import { formatCount } from '../lib/logic/format'
  import ProjectRow from './ProjectRow.svelte'

  const RULES = 'https://support.hypixel.net/hc/en-us/articles/6472550754962-Hypixel-Allowed-Modifications'

  let { kind }: { kind: ProjectKind } = $props()
  const store = useStore()
  const id = $props.id()
  const thing = $derived(kind === 'mod' ? 'mod' : 'resource pack')
  const things = $derived(`${thing}s`)

  let query = $state('')
  let category = $state('')
  let items = $state<Project[]>([])
  let total = $state<number | null>(null)
  let error = $state<AppError | null>(null)
  let loading = $state(false)
  const heading = $derived.by(() => {
    if (total === null) return 'Looking on Modrinth'
    if (total === 0) return `No ${things} found`
    return total === 1 ? `1 ${thing}` : `${formatCount(total)} ${things}`
  })
  // Answers can arrive out of order; only the last question counts.
  let asked = 0

  async function ask(offset: number) {
    const mine = ++asked
    loading = true
    const found = await store.search({ kind, query, category: category || undefined, offset })
    if (mine !== asked) return
    loading = false
    error = found.state === 'failed' ? found.error : null
    if (found.state !== 'ready') return
    items = offset > 0 ? joined(items, found.value.items) : found.value.items
    total = found.value.total
  }

  let typing: ReturnType<typeof setTimeout> | undefined
  function typed() {
    clearTimeout(typing)
    typing = setTimeout(() => void ask(0), 300)
  }

  // Typing asks for itself, after a pause. Without untrack, the query read in ask would run this on every key.
  $effect(() => {
    void [kind, category]
    untrack(() => void ask(0))
    return () => clearTimeout(typing)
  })

  function submitted(event: SubmitEvent) {
    event.preventDefault()
    clearTimeout(typing)
    void ask(0)
  }

  const added = (project: Project) => (items = items.map((p) => (p.id === project.id ? { ...p, standing: 'installed' } : p)))
</script>

<search>
  <form onsubmit={submitted}>
    <div class="find">
      <Search size={16} aria-hidden="true" />
      <label class="sr-only" for="{id}-query">Search Modrinth</label>
      <input
        id="{id}-query" type="search" class="field" placeholder="Search {things} on Modrinth" enterkeyhint="search"
        autocomplete="off" autocorrect="off" autocapitalize="none" spellcheck="false" bind:value={query} oninput={typed}
      />
    </div>
    {#if kind === 'resourcepack'}
      <label class="sr-only" for="{id}-category">Kind of pack</label>
      <select id="{id}-category" class="field" bind:value={category}>
        {#each CATEGORIES as choice (choice.value)}<option value={choice.value}>{choice.label}</option>{/each}
      </select>
    {/if}
  </form>
</search>

<p class="desc">
  {#if kind === 'mod'}
    Made by other people, not by Gooseify. Hypixel doesn't allow every kind of mod, so
    <button type="button" class="link" onclick={() => store.openUrl(RULES)}>check its rules</button> before you add one
  {:else}
    Made by other people, not by Gooseify. The last pack you switch on is drawn over the others
  {/if}
</p>

{#if error}
  <div class="empty" role="alert">
    <p>{error.title}</p>
    <p class="desc">{error.detail}</p>
    <button type="button" class="btn" onclick={() => ask(0)}>Try again</button>
  </div>
{:else}
  <section class="section" aria-busy={loading}>
    <h2><span role="status">{heading}</span></h2>
    {#if items.length > 0}
      <ul class="group">
        {#each items as project (project.id)}<ProjectRow {kind} {project} onadded={() => added(project)} />{/each}
      </ul>
    {/if}
  </section>
  {#if total !== null && items.length < total}
    <button type="button" class="btn more" disabled={loading} onclick={() => ask(items.length)}>Show more</button>
  {/if}
{/if}

<style>
  search { display: block; }
  form { display: flex; gap: 8px; }
  .find { position: relative; flex: 1; min-width: 0; }
  .find :global(svg) { position: absolute; left: 12px; top: 8px; color: var(--muted); }
  .find input { width: 100%; padding-left: 36px; }
  select { flex: none; padding-right: 8px; cursor: pointer; }
  .link { padding: 0; border: 0; background: none; color: var(--accent); font: inherit; cursor: pointer; }
  .link:hover { text-decoration: underline; }
  .more { justify-self: center; }
  .empty { display: grid; gap: 4px; justify-items: start; padding: 16px; border: 1px dashed var(--hairline-strong); border-radius: var(--radius-panel); }
  .empty .btn { margin-top: 8px; }
</style>
