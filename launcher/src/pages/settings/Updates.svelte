<script lang="ts">
  import { useStore } from '../../lib/context'
  import type { Settings } from '../../lib/ipc'
  import { formatBytes } from '../../lib/logic/format'
  import { isBusy } from '../../lib/logic/play'
  import Markdown from '../../ui/Markdown.svelte'
  import Progress from '../../ui/Progress.svelte'
  import Row from '../../ui/Row.svelte'
  import Segmented from '../../ui/Segmented.svelte'
  import Switch from '../../ui/Switch.svelte'

  const store = useStore()
  const settings = $derived(store.settings!)
  const channels: { value: Settings['channel']; label: string }[] = [
    { value: 'stable', label: 'Stable' },
    { value: 'beta', label: 'Beta' },
  ]
  const progress = $derived(store.updateProgress)
  const status = $derived(
    { unknown: 'Not checked yet', checking: 'Checking', done: 'Up to date', failed: "Couldn't check. Try again when you're online" }[store.updateCheck],
  )
  const game = $derived.by(() => {
    const { installedVersion: have, latestVersion: latest } = store.game
    if (!have) return 'Installs the first time you play'
    if (latest && latest !== have) return `${have} installed, ${latest} is out`
    return `${have} installed`
  })
</script>

<section class="section">
  <h2>Installed</h2>
  <div class="group">
    <Row
      title="Launcher {store.info?.version ?? ''}"
      detail={store.update ? `Version ${store.update.version} is ready to install` : status}
    >
      {#if store.update}
        <button type="button" class="btn primary" disabled={progress !== null || isBusy(store.game)} onclick={() => store.installUpdate()}>
          Install and restart
        </button>
      {:else}
        <button type="button" class="btn" disabled={store.updateCheck === 'checking'} onclick={() => store.checkUpdate()}>Check now</button>
      {/if}
    </Row>
    {#if store.update}
      <div class="notes">
        {#if progress}
          <p class="desc">{progress.total ? `${formatBytes(progress.done)} of ${formatBytes(progress.total)}` : 'Downloading'}</p>
          <Progress value={progress.total ? progress.done / progress.total : null} label="Downloading the update" />
        {:else if isBusy(store.game)}
          <p class="desc">Close the game first</p>
        {/if}
        <Markdown source={store.update.notes} />
      </div>
    {/if}
    <Row title="Gooseify for 1.8.9" detail={game} />
  </div>
</section>

<section class="section">
  <h2>How updates arrive</h2>
  <div class="group">
    <Row title="Channel" detail={settings.channel === 'beta' ? 'New things early, with more rough edges' : 'Releases that have been tried first'}>
      <Segmented legend="Channel" value={settings.channel} options={channels} onchange={(channel) => store.saveSettings({ channel })} />
    </Row>
    <Row title="Automatic updates" detail="Install new versions before the game starts">
      <Switch label="Automatic updates" checked={settings.autoUpdate} onchange={(autoUpdate) => store.saveSettings({ autoUpdate })} />
    </Row>
  </div>
</section>

<style>
  .notes { display: grid; gap: 8px; padding: 12px 16px; }
</style>
