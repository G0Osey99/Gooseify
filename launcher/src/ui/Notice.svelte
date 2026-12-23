<script lang="ts">
  import X from '@lucide/svelte/icons/x'
  import { useStore } from '../lib/context'

  const store = useStore()

  // Good news leaves by itself; problems stay until dismissed.
  $effect(() => {
    if (store.notice?.tone !== 'info') return
    const timer = setTimeout(() => (store.notice = null), 5000)
    return () => clearTimeout(timer)
  })
</script>

<div role="status">
  {#if store.notice}
    <div class="notice stripe" data-tone={store.notice.tone === 'info' ? 'good' : store.notice.tone}>
      <div>
        <p class="title">{store.notice.title}</p>
        {#if store.notice.detail}<p class="desc">{store.notice.detail}</p>{/if}
      </div>
      <button type="button" class="btn icon" aria-label="Dismiss" onclick={() => (store.notice = null)}><X size={16} aria-hidden="true" /></button>
    </div>
  {/if}
</div>

<style>
  .notice { position: fixed; right: 16px; bottom: 16px; display: flex; align-items: center; gap: 12px; max-width: 360px; padding: 12px 8px 12px 16px; border: 1px solid var(--hairline-strong); border-radius: var(--radius-panel); background: var(--card); z-index: 5; }
  .title { font-weight: 600; }
</style>
