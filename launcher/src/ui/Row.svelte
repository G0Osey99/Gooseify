<script lang="ts">
  import type { Snippet } from 'svelte'

  interface Props {
    title: string
    detail?: string
    children?: Snippet
  }
  let { title, detail = '', children }: Props = $props()
</script>

<div class="row">
  <div class="text">
    <p>{title}</p>
    {#if detail}<p class="desc">{detail}</p>{/if}
  </div>
  {#if children}<div class="control">{@render children()}</div>{/if}
</div>

<style>
  .row { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 8px 24px; min-height: 56px; padding: 12px 16px; }
  .text { flex: 1 1 240px; min-width: 0; overflow-wrap: anywhere; }
  .control { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
</style>
