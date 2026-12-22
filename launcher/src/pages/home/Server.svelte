<script lang="ts">
  import { onMount } from 'svelte'
  import { useStore } from '../../lib/context'
  import { formatCount, pingTone } from '../../lib/logic/format'
  import { isBusy } from '../../lib/logic/play'
  import { HYPIXEL } from '../../lib/store.svelte'

  const store = useStore()
  const status = $derived(store.server.state === 'ready' && store.server.value.online ? store.server.value : null)
  const summary = $derived.by(() => {
    if (store.server.state === 'loading') return 'Checking'
    if (store.server.state === 'failed') return "Can't reach it from here"
    return status ? HYPIXEL : 'Not answering'
  })

  onMount(() => {
    const timer = setInterval(() => void store.refreshServer(), 60_000)
    return () => clearInterval(timer)
  })
</script>

<section class="server stripe" data-tone={status ? 'good' : store.server.state === 'loading' ? undefined : 'bad'} aria-label="Hypixel">
  <div class="name">
    <h2>Hypixel</h2>
    <p class="desc">{summary}</p>
  </div>
  {#if status}
    <dl>
      <div><dt>Players</dt><dd>{formatCount(status.players)}</dd></div>
      <div><dt>Ping</dt><dd data-tone={pingTone(status.pingMs)}>{status.pingMs} ms</dd></div>
    </dl>
  {/if}
  <button type="button" class="btn" disabled={isBusy(store.game)} onclick={() => store.playGame(HYPIXEL)}>Play on Hypixel</button>
</section>

<style>
  .server { display: flex; align-items: center; flex-wrap: wrap; gap: 12px 24px; padding: 12px 16px 12px 24px; border: 1px solid var(--hairline); border-radius: var(--radius-panel); background: var(--card); }
  .name { flex: 1; min-width: 120px; }
  dl { display: flex; gap: 24px; margin: 0; }
  dl div { min-width: 56px; text-align: right; }
  dt { color: var(--muted); font-size: 12px; }
  dd { margin: 0; font-weight: 600; }
  dd[data-tone] { color: var(--tone); }
</style>
