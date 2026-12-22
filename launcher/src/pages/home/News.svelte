<script lang="ts">
  import ChevronRight from '@lucide/svelte/icons/chevron-right'
  import ExternalLink from '@lucide/svelte/icons/external-link'
  import { useStore } from '../../lib/context'
  import { formatDate } from '../../lib/logic/format'
  import Markdown from '../../ui/Markdown.svelte'

  const store = useStore()
  const items = $derived(store.news.state === 'ready' ? store.news.value : [])
</script>

<section class="section" aria-label="Release notes">
  <h2>Release notes</h2>
  {#if items.length > 0}
    <div class="group">
      {#each items as item, i (item.version)}
        <details open={i === 0}>
          <summary>
            <ChevronRight size={16} aria-hidden="true" />
            <span class="title">{item.title}</span>
            <span class="desc">{item.version} · {formatDate(item.date)}</span>
          </summary>
          <div class="body">
            <Markdown source={item.body} />
            <button type="button" class="btn plain" onclick={() => store.openUrl(item.url)}><ExternalLink size={16} aria-hidden="true" />View on GitHub</button>
          </div>
        </details>
      {/each}
    </div>
  {:else}
    <div class="group empty">
      {#if store.news.state === 'loading'}
        <p class="desc">Getting release notes</p>
      {:else if store.news.state === 'failed'}
        <p class="desc">Release notes didn't load. Check your connection</p>
        <button type="button" class="btn" onclick={() => store.loadNews()}>Try again</button>
      {:else}
        <p class="desc">Notes appear here with the first release</p>
      {/if}
    </div>
  {/if}
</section>

<style>
  summary { display: flex; align-items: center; gap: 8px; min-height: 48px; padding: 8px 16px 8px 12px; cursor: pointer; list-style: none; }
  summary::-webkit-details-marker { display: none; }
  summary :global(svg) { flex: none; color: var(--muted); transition: rotate var(--fast); }
  details[open] summary :global(svg) { rotate: 90deg; }
  summary:focus-visible { outline-offset: -2px; border-radius: var(--radius-panel); }
  .title { flex: 1; min-width: 0; font-weight: 600; }
  .body { display: grid; justify-items: start; gap: 8px; padding: 0 16px 12px 36px; }
  .body .btn { margin-left: -12px; }
  .empty { display: flex; align-items: center; justify-content: space-between; gap: 16px; min-height: 56px; padding: 12px 16px; }
  .empty > * + * { border: 0; }
</style>
