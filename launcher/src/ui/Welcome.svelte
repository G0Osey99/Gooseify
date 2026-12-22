<script lang="ts">
  import Goose from './Goose.svelte'
  import { tick } from 'svelte'
  import { useStore } from '../lib/context'
  import ImportSourceCard from './ImportSourceCard.svelte'
  import MemoryField from './MemoryField.svelte'
  import Head from './Head.svelte'

  type Step = 'signin' | 'import' | 'memory'
  const TITLES: Record<Step, [string, string]> = {
    signin: ['Sign in', 'Use the Microsoft account that owns Minecraft. You can also do this later, before you first play'],
    import: ['Bring your settings', 'Found in other launchers on this computer. Files are copied, not moved'],
    memory: ['Set the memory', 'You can change this any time in Settings'],
  }

  const store = useStore()
  const steps = $derived<Step[]>(['signin', ...(store.sources.length ? (['import'] as const) : []), 'memory'])
  let index = $state(0)
  let heading = $state<HTMLElement>()
  const step = $derived(steps[Math.min(index, steps.length - 1)]!)
  const last = $derived(index >= steps.length - 1)
  const signedIn = $derived(store.account && !store.account.expired)

  async function next() {
    if (last) return store.saveSettings({ onboarded: true })
    index++
    await tick()
    heading?.focus()
  }
</script>

<main>
  <div class="column">
    <p class="brand"><Goose size={24} strokeWidth={1.75} />Gooseify</p>
    <ol class="steps" aria-hidden="true">
      {#each steps as name, i (name)}<li class={{ done: i <= index }}></li>{/each}
    </ol>
    <p class="desc">Step {index + 1} of {steps.length}</p>
    <h1 tabindex="-1" bind:this={heading}>{TITLES[step][0]}</h1>
    <p class="intro">{TITLES[step][1]}</p>

    {#if step === 'signin'}
      {#if signedIn}
        <div class="group who"><Head name={store.account!.name} /><p>Signed in as {store.account!.name}</p></div>
      {/if}
    {:else if step === 'import'}
      {#each store.sources as source (source.id)}
        <div class="group"><ImportSourceCard {source} /></div>
      {/each}
    {:else}
      <div class="group"><MemoryField /></div>
    {/if}

    <div class="foot">
      {#if step === 'signin' && !signedIn}
        <button type="button" class="btn primary" onclick={() => store.login()}>Sign in with Microsoft</button>
        <button type="button" class="btn plain" onclick={next}>Later</button>
      {:else if step === 'signin'}
        <button type="button" class="btn primary" onclick={next}>Continue</button>
      {:else}
        <button type="button" class="btn primary" onclick={next}>{last ? 'Finish' : 'Continue'}</button>
        {#if !last}<button type="button" class="btn plain" onclick={next}>Skip</button>{/if}
      {/if}
    </div>
  </div>
</main>

<style>
  main { height: 100%; overflow: auto; }
  .column { display: grid; grid-template-columns: minmax(0, 1fr); gap: 12px; width: min(480px, calc(100% - 48px)); margin: 0 auto; padding: clamp(48px, 12vh, 128px) 0 32px; }
  .brand { display: flex; align-items: center; gap: 10px; margin-bottom: 24px; font-size: 18px; font-weight: 600; }
  .steps { display: flex; gap: 4px; }
  .steps li { width: 32px; height: 3px; border-radius: 2px; background: var(--raised-hover); }
  .steps li.done { background: var(--accent); }
  h1 { font-size: 28px; letter-spacing: -0.02em; }
  h1:focus { outline: none; }
  .intro { margin: -4px 0 12px; color: var(--soft); }
  .who { display: flex; align-items: center; gap: 12px; padding: 12px 16px; }
  .foot { display: flex; gap: 8px; margin-top: 12px; }
</style>
