<script lang="ts">
  import Goose from '../../ui/Goose.svelte'
  import Play from '@lucide/svelte/icons/play'
  import Square from '@lucide/svelte/icons/square'
  import { useStore } from '../../lib/context'
  import type { PlayAction } from '../../lib/logic/play'
  import Progress from '../../ui/Progress.svelte'

  const store = useStore()
  const view = $derived(store.play)
  const version = $derived(store.game.installedVersion)
  const repairing = (action: PlayAction) => action === 'repair' && store.game.phase !== 'failed' && store.game.phase !== 'idle'
  // Announced without the ticking clock and percentage, or a screen reader would never stop.
  const announcement = $derived(view.kind === 'downloading' ? 'Downloading' : view.title)
</script>

<section class="panel stripe" data-tone={view.tone} aria-label="Play">
  <div class="mark" aria-hidden="true"><Goose size={256} strokeWidth={0.6} /></div>
  <p class="desc">Minecraft 1.8.9{version ? ` · Gooseify ${version}` : ''}</p>
  <h1 class={{ long: view.title.length > 24 }}>{view.title}</h1>
  <p class="detail selectable">{view.detail}</p>
  <div class="actions">
    {#if view.primary}
      <button type="button" class="btn primary large" onclick={() => store.act(view.primary!.action)}>
        {#if view.primary.action === 'play'}<Play size={18} fill="currentColor" aria-hidden="true" />{/if}
        {view.primary.label}
      </button>
    {/if}
    {#each view.secondary as button (button.label)}
      <button type="button" class="btn" disabled={repairing(button.action)} onclick={() => store.act(button.action)}>
        {#if button.label === 'Stop'}<Square size={12} fill="currentColor" aria-hidden="true" />{/if}
        {button.label}
      </button>
    {/each}
    {#if view.progress}
      <div class="progress">
        <p class="desc">{view.progress.text}</p>
        <Progress value={view.progress.value} label={view.detail} />
      </div>
    {/if}
  </div>
  <p class="sr-only" aria-live="polite">{announcement}</p>
</section>

<style>
  .panel { display: flex; flex-direction: column; min-height: clamp(232px, 36vh, 360px); overflow: hidden; padding: 20px 24px 24px; border: 1px solid var(--hairline); border-radius: var(--radius-panel); background: var(--card); isolation: isolate; }
  .panel::before { top: 20px; bottom: 24px; }
  .mark :global(svg) { width: clamp(256px, 40vh, 380px); height: auto; }
  .mark { position: absolute; z-index: -1; right: -24px; bottom: -28px; color: rgb(237 237 237 / 10%); pointer-events: none; }
  h1 { max-width: 560px; margin-top: 20px; font-size: 34px; line-height: 1.15; letter-spacing: -0.025em; }
  h1.long { font-size: 24px; }
  .detail { max-width: 480px; min-height: 20px; margin-top: 4px; color: var(--soft); }
  .actions { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; min-height: 48px; margin-top: auto; padding-top: 24px; }
  .progress { flex: 1 1 100%; order: -1; display: grid; gap: 8px; margin-bottom: 8px; }
  .progress p { min-height: 18px; }
</style>
