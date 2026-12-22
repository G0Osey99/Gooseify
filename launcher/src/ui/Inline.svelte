<script lang="ts">
  import type { Inline } from '../lib/logic/markdown'
  import { useStore } from '../lib/context'

  let { content }: { content: Inline[] } = $props()
  const store = useStore()

  function open(event: MouseEvent, url: string) {
    event.preventDefault()
    store.openUrl(url)
  }
</script>

{#each content as part, i (i)}{#if part.type === 'code'}<code>{part.text}</code>{:else if part.type === 'strong'}<strong>{part.text}</strong>{:else if part.type === 'em'}<em>{part.text}</em>{:else if part.type === 'link'}<a href={part.url} onclick={(e) => open(e, part.url)}>{part.text}</a>{:else}{part.text}{/if}{/each}

<style>
  code { padding: 1px 4px; border-radius: var(--radius-badge); background: var(--raised); font: 500 12px var(--mono); }
  strong { font-weight: 600; color: var(--text); }
  a { color: var(--text); text-decoration: underline; text-decoration-color: var(--muted); text-underline-offset: 2px; }
</style>
