<script lang="ts">
  import Goose from './ui/Goose.svelte'
  import { onMount } from 'svelte'
  import { createBackend } from './lib/backend'
  import { Store } from './lib/store.svelte'
  import Shell from './ui/Shell.svelte'

  let store = $state.raw<Store>()

  onMount(() => {
    void createBackend().then((backend) => {
      store = new Store(backend)
      return store.start()
    })
  })
</script>

{#if store?.ready}
  <Shell {store} />
{:else}
  <div data-tauri-drag-region><Goose size={40} strokeWidth={1.5} label="Gooseify is starting" /></div>
{/if}

<style>
  div { display: grid; place-items: center; height: 100%; color: var(--muted); }
</style>
