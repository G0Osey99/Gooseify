<script lang="ts">
  import CircleAlert from '@lucide/svelte/icons/circle-alert'
  import ExternalLink from '@lucide/svelte/icons/external-link'
  import { useStore } from '../lib/context'
  import { signInProblem } from '../lib/logic/signin'
  import Progress from './Progress.svelte'

  const store = useStore()
  let dialog = $state<HTMLDialogElement>()
  const problem = $derived(store.signIn.status === 'failed' ? signInProblem(store.signIn.error) : null)

  $effect(() => {
    const open = store.signIn.status !== 'closed'
    if (open && !dialog?.open) dialog?.showModal()
    if (!open && dialog?.open) dialog.close()
  })

  function dismissed(event: Event) {
    event.preventDefault()
    void store.cancelLogin()
  }
</script>

<dialog bind:this={dialog} aria-labelledby="signin-title" oncancel={dismissed}>
  {#if problem}
    <h1 id="signin-title"><CircleAlert size={20} aria-hidden="true" />{problem.title}</h1>
    <p class="body" role="alert">{problem.detail}</p>
    <div class="actions">
      <button type="button" class="btn plain" onclick={() => store.cancelLogin()}>Close</button>
      <span></span>
      {#if problem.link}
        <button type="button" class="btn" onclick={() => store.openUrl(problem.link!.url)}>
          <ExternalLink size={16} aria-hidden="true" />{problem.link.label}
        </button>
      {/if}
      {#if problem.retry}
        <button type="button" class="btn primary" onclick={() => store.login()}>{problem.retry}</button>
      {/if}
    </div>
  {:else}
    <h1 id="signin-title">Sign in with your browser</h1>
    <p class="body">Finish signing in there with the Microsoft account that owns Minecraft. This window continues by itself.</p>
    <Progress value={null} label="Waiting for the browser" />
    <div class="actions">
      <button type="button" class="btn plain" onclick={() => store.cancelLogin()}>Cancel</button>
      <span></span>
      <button type="button" class="btn" onclick={() => store.reopenLogin()}><ExternalLink size={16} aria-hidden="true" />Open again</button>
    </div>
  {/if}
</dialog>

<style>
  h1 { display: flex; align-items: center; gap: 8px; }
  h1 :global(svg) { flex: none; color: var(--bad); }
  .body { margin: 8px 0 16px; color: var(--soft); }
  .actions { display: flex; gap: 8px; margin-top: 24px; }
  .actions span { flex: 1; }
</style>
