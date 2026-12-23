<script lang="ts">
  import { useStore } from '../lib/context'
  import { formatBytes } from '../lib/logic/format'
  import Progress from './Progress.svelte'

  const store = useStore()
  let dialog = $state<HTMLDialogElement>()
  const progress = $derived(store.updateProgress)

  $effect(() => {
    if (progress && !dialog?.open) dialog?.showModal()
    if (!progress && dialog?.open) dialog.close()
  })

  function cancel(event: Event) {
    event.preventDefault()
    void store.cancelUpdate()
  }
</script>

<!-- Closing is the backend's answer to stopping the download: once that's done, installing can't be stopped. -->
<dialog bind:this={dialog} aria-labelledby="updating-title" closedby="none" oncancel={cancel}>
  <h1 id="updating-title">Updating Gooseify{store.update ? ` to ${store.update.version}` : ''}</h1>
  <p class="body">It opens again by itself when it's done</p>
  <Progress value={progress?.total ? progress.done / progress.total : null} label="Downloading the update" />
  <p class="desc">{progress?.total ? `${formatBytes(progress.done)} of ${formatBytes(progress.total)}` : 'Downloading'}</p>
  <div class="actions"><button type="button" class="btn" onclick={() => store.cancelUpdate()}>Not now</button></div>
</dialog>

<style>
  .body { margin: 8px 0 16px; color: var(--soft); }
  .desc { margin-top: 8px; }
  .actions { display: flex; justify-content: flex-end; margin-top: 16px; }
</style>
