<script lang="ts">
  import { useStore } from '../lib/context'
  import { formatGb } from '../lib/logic/format'
  import { memoryAdvice, memoryBounds, memoryMarks, recommendMemory, STEP_MB } from '../lib/logic/memory'

  const store = useStore()
  const total = $derived(store.info?.totalMemoryMb ?? 8192)
  const bounds = $derived(memoryBounds(total))
  const best = $derived(recommendMemory(total))
  // Follows the slider while it's dragged; saved when it's let go.
  let value = $derived(store.settings?.memoryMb ?? best)
  const advice = $derived(memoryAdvice(value, total))
  const place = (mb: number) => (bounds.max === bounds.min ? 0 : (mb - bounds.min) / (bounds.max - bounds.min))
  const save = (memoryMb: number) => store.saveSettings({ memoryMb })
</script>

<div class="memory">
  <div class="head">
    <label for="memory">Memory for the game</label>
    <output for="memory">{formatGb(value)}</output>
  </div>
  <p class="desc">This computer has {formatGb(Math.round(total / 1024) * 1024)}</p>
  <input
    id="memory"
    type="range"
    min={bounds.min}
    max={bounds.max}
    step={STEP_MB}
    {value}
    aria-valuetext={formatGb(value)}
    style:--filled={place(value)}
    oninput={(e) => (value = Number(e.currentTarget.value))}
    onchange={(e) => save(Number(e.currentTarget.value))}
  />
  <div class="marks" aria-hidden="true">
    {#each memoryMarks(total) as mark (mark)}
      <span style:--at={place(mark)}>{formatGb(mark)}</span>
    {/each}
  </div>
  <div class="advice">
    <p class={['desc', { caution: advice.tone === 'caution' }]} aria-live="polite">{advice.text}</p>
    {#if value !== best}
      <button type="button" class="btn" onclick={() => save(best)}>Use {formatGb(best)}</button>
    {/if}
  </div>
</div>

<style>
  .memory { padding: 12px 16px; }
  .head { display: flex; justify-content: space-between; gap: 16px; }
  output { font-weight: 600; }
  input { appearance: none; -webkit-appearance: none; display: block; width: 100%; height: 20px; margin: 12px 0 0; background: transparent; cursor: pointer; }
  input::-webkit-slider-runnable-track {
    height: 4px;
    border-radius: 2px;
    background-image: linear-gradient(var(--accent), var(--accent));
    background-color: var(--raised-hover);
    background-repeat: no-repeat;
    background-size: calc(var(--filled) * (100% - 16px) + 8px) 100%;
  }
  input::-webkit-slider-thumb { appearance: none; -webkit-appearance: none; width: 16px; height: 16px; margin-top: -6px; border: 0; border-radius: 50%; background: var(--text); }
  .marks { position: relative; height: 18px; margin: 0 8px; color: var(--muted); font-size: 12px; }
  .marks span { position: absolute; left: calc(var(--at) * 100%); translate: calc(var(--at) * -100% + (var(--at) - 0.5) * 16px * -1) 0; white-space: nowrap; }
  .advice { display: flex; align-items: center; justify-content: space-between; gap: 16px; min-height: 32px; margin-top: 8px; }
  .caution { color: var(--caution); }
</style>
