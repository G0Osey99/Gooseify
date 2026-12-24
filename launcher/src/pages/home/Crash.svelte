<script lang="ts">
  import Copy from '@lucide/svelte/icons/copy'
  import ExternalLink from '@lucide/svelte/icons/external-link'
  import X from '@lucide/svelte/icons/x'
  import { useStore } from '../../lib/context'
  import { copyText } from '../../lib/clipboard'
  import { DISCORD_URL } from '../../lib/credits'
  import { formatWhen } from '../../lib/logic/format'

  const store = useStore()

  async function copy() {
    const ok = await store.run(() => copyText(store.crashReport()))
    if (ok) store.say('Crash report copied', 'It has no tokens, user name or chat')
  }
</script>

{#if store.crash}
  <section class="crash stripe" data-tone="bad" aria-label="Last crash">
    <div class="text selectable">
      <h2>The game crashed {formatWhen(store.crash.at, store.now)}</h2>
      <p class="desc">{store.crash.cause ?? 'The cause is not a known one. The report has the details'}</p>
      {#if store.crash.mod}<p class="desc">The report points at {store.crash.mod}</p>{/if}
    </div>
    <button type="button" class="btn" onclick={copy}><Copy size={16} aria-hidden="true" />Copy report</button>
    <button type="button" class="btn" onclick={() => store.openUrl(DISCORD_URL)}><ExternalLink size={16} aria-hidden="true" />Get help</button>
    <button type="button" class="btn icon" aria-label="Dismiss crash" title="Dismiss" onclick={() => store.dismissCrash()}><X size={16} aria-hidden="true" /></button>
  </section>
{/if}

<style>
  .crash { display: flex; align-items: center; gap: 8px; padding: 12px 8px 12px 24px; border: 1px solid var(--hairline); border-radius: var(--radius-panel); background: var(--card); }
  .text { flex: 1; min-width: 0; margin-right: 8px; }
</style>
