<script lang="ts">
  import { useStore } from '../../lib/context'
  import ImportSourceCard from '../../ui/ImportSourceCard.svelte'

  const store = useStore()
</script>

<section class="section">
  <h2>From other launchers</h2>
  {#if store.sources.length > 0}
    <p class="desc">Files are copied. The other launcher stays as it is, and settings you already have here are replaced</p>
    {#each store.sources as source (source.id)}
      <div class="group"><ImportSourceCard {source} /></div>
    {/each}
  {:else}
    <div class="group"><p class="empty desc">No other launcher was found on this computer. Ones with settings to bring over are listed here</p></div>
  {/if}
</section>

<style>
  .empty { padding: 16px; }
</style>
