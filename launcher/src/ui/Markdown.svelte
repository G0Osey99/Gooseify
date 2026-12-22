<script lang="ts">
  import { parseMarkdown } from '../lib/logic/markdown'
  import Inline from './Inline.svelte'

  let { source }: { source: string } = $props()
  const blocks = $derived(parseMarkdown(source))
</script>

<div class="notes selectable">
  {#each blocks as block, i (i)}
    {#if block.type === 'heading'}
      <h4><Inline content={block.content} /></h4>
    {:else if block.type === 'paragraph'}
      <p><Inline content={block.content} /></p>
    {:else if block.type === 'list'}
      <ul>
        {#each block.items as item, j (j)}<li><Inline content={item} /></li>{/each}
      </ul>
    {:else}
      <pre>{block.text}</pre>
    {/if}
  {/each}
</div>

<style>
  .notes { display: grid; gap: 8px; color: var(--soft); overflow-wrap: anywhere; }
  h4 { margin: 4px 0 0; color: var(--text); font-size: 14px; font-weight: 600; }
  ul { margin: 0; padding-left: 18px; }
  li { padding: 1px 0; }
  li::marker { color: var(--muted); }
  pre { margin: 0; padding: 8px 12px; border-radius: var(--radius); background: var(--window); font: 500 12px/1.6 var(--mono); white-space: pre-wrap; }
</style>
