<script lang="ts">
  import Check from '@lucide/svelte/icons/check'
  import { tick } from 'svelte'
  import { useStore } from '../lib/context'
  import Goose from './Goose.svelte'
  import Head from './Head.svelte'
  import ImportSourceCard from './ImportSourceCard.svelte'
  import MemoryField from './MemoryField.svelte'

  type Step = 'signin' | 'import' | 'memory'
  const TITLES: Record<Step, [string, string]> = {
    signin: ['Sign in', 'Use the Microsoft account that owns Minecraft. You can also do this later, before you first play'],
    import: ['Bring your settings', 'Found in other launchers on this computer. Files are copied, not moved'],
    memory: ['Set the memory', 'You can change this any time in Settings'],
  }

  const store = useStore()
  const steps = $derived<Step[]>(['signin', ...(store.sources.length ? (['import'] as const) : []), 'memory'])
  let index = $state(0)
  let imported = $state(false)
  let heading = $state<HTMLElement>()
  let scroller = $state<HTMLElement>()
  const step = $derived(steps[Math.min(index, steps.length - 1)]!)
  const last = $derived(index >= steps.length - 1)
  const signedIn = $derived(store.account && !store.account.expired)

  // Leaving one for later isn't doing it.
  const done = (name: Step, i: number) => i < index && (name === 'signin' ? signedIn : name !== 'import' || imported)

  async function next() {
    if (last) return store.saveSettings({ onboarded: true })
    index++
    await tick()
    if (scroller) scroller.scrollTop = 0
    heading?.focus()
  }
</script>

<div class="welcome">
  <aside>
    <p class="brand"><Goose size={32} strokeWidth={1.75} />Gooseify</p>
    <p class="about">Minecraft 1.8.9 for Hypixel</p>
    <ol class="steps" aria-label="Setup">
      {#each steps as name, i (name)}
        <li class={{ done: done(name, i), now: name === step }} aria-current={name === step ? 'step' : undefined}>
          <span class="mark" aria-hidden="true">{#if done(name, i)}<Check size={14} />{:else}{i + 1}{/if}</span>
          {TITLES[name][0]}{#if done(name, i)}<span class="sr-only">, done</span>{/if}
        </li>
      {/each}
    </ol>
    <div class="art"><Goose size={440} strokeWidth={1.6} /></div>
  </aside>

  <main bind:this={scroller}>
    <div class="column">
      <h1 tabindex="-1" bind:this={heading}>{TITLES[step][0]}</h1>
      <p class="intro">{TITLES[step][1]}</p>

      {#if step === 'signin'}
        {#if signedIn}
          <div class="group who"><Head name={store.account!.name} /><p>Signed in as {store.account!.name}</p></div>
        {/if}
      {:else if step === 'import'}
        {#each store.sources as source (source.id)}
          <div class="group"><ImportSourceCard {source} onimported={() => (imported = true)} /></div>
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
        {:else if step === 'import' && !imported}
          <!-- Not just Continue: with the boxes ticked above, that would read as if it imported them. -->
          <button type="button" class="btn" onclick={next}>Continue without importing</button>
        {:else}
          <button type="button" class="btn primary" onclick={next}>{last ? 'Finish' : 'Continue'}</button>
        {/if}
      </div>
    </div>
  </main>
</div>

<style>
  .welcome { display: grid; grid-template-columns: clamp(300px, 36%, 440px) minmax(0, 1fr); height: 100%; }

  aside { position: relative; display: flex; flex-direction: column; min-height: 0; padding: 64px 40px 40px; overflow: hidden; background: var(--sidebar); border-right: 1px solid var(--hairline); }
  .brand { display: flex; align-items: center; gap: 12px; font-size: 24px; font-weight: 600; letter-spacing: -0.02em; }
  .brand :global(svg) { color: var(--accent); }
  .about { margin-top: 4px; color: var(--soft); }
  .steps { display: grid; gap: 16px; margin-top: 40px; }
  .steps li { display: flex; align-items: center; gap: 12px; color: var(--muted); }
  .steps .now { color: var(--text); font-weight: 600; }
  .steps .done { color: var(--soft); }
  .mark { display: grid; place-items: center; flex: none; width: 24px; height: 24px; border-radius: 50%; background: var(--raised); font-size: 12px; font-weight: 600; }
  .now .mark { background: var(--accent); color: var(--on-accent); }
  .done .mark { color: var(--accent); }
  /* The goose from the game's main menu, off the corner. */
  .art { position: absolute; right: -112px; bottom: -72px; color: var(--card); pointer-events: none; }
  .brand, .about, .steps { position: relative; z-index: 1; }

  main { min-width: 0; overflow: auto; }
  .column { display: grid; grid-template-columns: minmax(0, 1fr); align-content: center; gap: 16px; width: min(560px, 100% - 96px); min-height: 100%; margin: 0 auto; padding: 56px 0; }
  h1 { font-size: 32px; line-height: 1.2; letter-spacing: -0.02em; }
  h1:focus { outline: none; }
  .intro { margin: -4px 0 8px; color: var(--soft); font-size: 16px; }
  .who { display: flex; align-items: center; gap: 12px; padding: 16px; }
  .foot { display: flex; gap: 8px; margin-top: 8px; }
  .foot .btn { height: 40px; padding: 0 20px; }
</style>
