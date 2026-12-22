<script lang="ts">
  import { onMount } from 'svelte'
  import { useStore } from '../lib/context'

  const store = useStore()
  let over = $state(false)

  function dropped(paths: string[]) {
    over = false
    store.page = 'mods'
    void store.addMods(paths)
  }

  onMount(() => {
    const stop = store.onFileDrop(dropped, (value) => (over = value))
    return () => void stop.then((unlisten) => unlisten())
  })
</script>

{#if over}
  <div><p>Drop to add as a mod</p></div>
{/if}

<style>
  div { position: fixed; inset: 8px; display: grid; place-items: center; border: 2px dashed var(--accent); border-radius: var(--radius-panel); background: rgb(15 15 16 / 92%); z-index: 20; pointer-events: none; }
  p { font-size: 20px; font-weight: 600; }
</style>
