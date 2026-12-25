<script lang="ts">
  import { provideStore } from '../lib/context'
  import type { Store } from '../lib/store.svelte'
  import Home from '../pages/Home.svelte'
  import Mods from '../pages/Mods.svelte'
  import Packs from '../pages/Packs.svelte'
  import Settings from '../pages/Settings.svelte'
  import Skins from '../pages/Skins.svelte'
  import DropTarget from './DropTarget.svelte'
  import Notice from './Notice.svelte'
  import Sidebar from './Sidebar.svelte'
  import SignIn from './SignIn.svelte'
  import Updating from './Updating.svelte'
  import Welcome from './Welcome.svelte'
  import WindowControls from './WindowControls.svelte'

  let { store: value }: { store: Store } = $props()
  // The store is one object for the life of the window.
  // svelte-ignore state_referenced_locally
  const store = provideStore(value)
  const pages = { home: Home, mods: Mods, packs: Packs, skins: Skins, settings: Settings }
  const Page = $derived(pages[store.page])
  let scroller = $state<HTMLElement>()

  $effect(() => {
    document.documentElement.dataset.os = store.info?.os ?? ''
    document.documentElement.dataset.motion = store.settings?.reduceMotion ? 'reduce' : ''
  })

  $effect(() => {
    if (store.game.phase !== 'running' && !store.crash) return
    const timer = setInterval(() => (store.now = Date.now()), 1000)
    return () => clearInterval(timer)
  })

  // A new page or section starts at its top.
  $effect(() => {
    void [store.page, store.section, store.views.mod, store.views.resourcepack]
    if (scroller) scroller.scrollTop = 0
  })
</script>

{#if store.settings && !store.settings.onboarded}
  <div class="titlebar" data-tauri-drag-region></div>
  <Welcome />
{:else}
  <div class="shell">
    <Sidebar />
    <main>
      <div class="titlebar-space" data-tauri-drag-region></div>
      <div class="page" bind:this={scroller}><Page /></div>
    </main>
  </div>
  <DropTarget />
{/if}

{#if store.info?.os === 'windows'}<WindowControls />{/if}
<SignIn />
<Updating />
<Notice />

<style>
  .shell { display: grid; grid-template-columns: 208px minmax(0, 1fr); height: 100%; }
  main { display: flex; flex-direction: column; min-width: 0; min-height: 0; }
  .titlebar-space { flex: none; height: 32px; }
  .titlebar { position: fixed; inset: 0 0 auto; height: 32px; z-index: 1; }
  .page { flex: 1; min-height: 0; overflow: auto; padding: 0 32px 32px; scrollbar-gutter: stable both-edges; container: page / inline-size; }
</style>
