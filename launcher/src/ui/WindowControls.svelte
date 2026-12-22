<script lang="ts">
  import Minus from '@lucide/svelte/icons/minus'
  import X from '@lucide/svelte/icons/x'
  import { useStore } from '../lib/context'

  const store = useStore()
</script>

<div>
  <button type="button" aria-label="Minimise" onclick={() => store.windowAction('minimize')}><Minus size={16} aria-hidden="true" /></button>
  <button type="button" class="close" aria-label="Close" onclick={() => store.windowAction('close')}><X size={16} aria-hidden="true" /></button>
</div>

<style>
  div { position: fixed; top: 0; right: 0; display: flex; z-index: 10; }
  button { display: grid; place-items: center; width: 46px; height: 32px; padding: 0; border: 0; background: transparent; color: var(--soft); cursor: default; }
  button:hover { background: var(--raised); color: var(--text); }
  button:focus-visible { outline-offset: -2px; }
  .close:hover { background: var(--bad); color: var(--on-accent); }
</style>
