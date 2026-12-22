<script lang="ts">
  import Copy from '@lucide/svelte/icons/copy'
  import { copyText } from '../../lib/clipboard'
  import { useStore } from '../../lib/context'
  import { filterLog, type LogFilter } from '../../lib/logic/log'
  import Segmented from '../../ui/Segmented.svelte'

  const store = useStore()
  let filter = $state<LogFilter>('all')
  let box = $state<HTMLElement>()
  let follow = true
  const lines = $derived(filterLog(store.log, filter))
  const options: { value: LogFilter; label: string }[] = [
    { value: 'all', label: 'All' },
    { value: 'warn', label: 'Warnings' },
    { value: 'error', label: 'Errors' },
  ]

  // Stay at the newest line unless the reader has scrolled up.
  $effect(() => {
    void lines.length
    if (box && follow) box.scrollTop = box.scrollHeight
  })

  function scrolled() {
    if (box) follow = box.scrollHeight - box.scrollTop - box.clientHeight < 24
  }

  async function copy() {
    const ok = await store.run(() => copyText(lines.map((l) => l.text).join('\n')))
    if (ok) store.say(`Copied ${lines.length} lines`, 'Read them over before you share them')
  }
</script>

<section class="section">
  <h2>Game log</h2>
  <div class="bar">
    <Segmented legend="Show" value={filter} {options} onchange={(next) => (filter = next)} />
    <button type="button" class="btn" disabled={lines.length === 0} onclick={copy}><Copy size={16} aria-hidden="true" />Copy</button>
  </div>
  <!-- svelte-ignore a11y_no_noninteractive_tabindex: the log scrolls, so the keyboard has to reach it -->
  <div class="log selectable" bind:this={box} onscroll={scrolled} tabindex="0" role="log" aria-label="Game log" aria-live="off">
    {#each lines as line, i (i)}
      <div class={line.level}>{line.text}</div>
    {:else}
      <p class="muted">{store.log.length === 0 ? 'Lines appear here while the game runs' : 'Nothing at this level'}</p>
    {/each}
  </div>
</section>

<style>
  .bar { display: flex; justify-content: space-between; gap: 8px; }
  .log { height: 280px; overflow: auto; padding: 8px 12px; border: 1px solid var(--hairline); border-radius: var(--radius-panel); background: var(--sidebar); color: var(--soft); font: 500 12px/1.7 var(--mono); white-space: pre-wrap; overflow-wrap: anywhere; }
  .log div { content-visibility: auto; contain-intrinsic-block-size: auto 20px; }
  .warn { color: var(--caution); }
  .error { color: var(--bad); }
</style>
