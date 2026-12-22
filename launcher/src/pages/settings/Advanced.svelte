<script lang="ts">
  import Folder from '@lucide/svelte/icons/folder'
  import { useStore } from '../../lib/context'
  import type { Folder as FolderName } from '../../lib/ipc'
  import { isBusy } from '../../lib/logic/play'
  import Row from '../../ui/Row.svelte'
  import LogViewer from './LogViewer.svelte'

  const store = useStore()
  const settings = $derived(store.settings!)
  const busy = $derived(isBusy(store.game))
  const folders: [FolderName, string][] = [
    ['game', 'Game'],
    ['mods', 'Mods'],
    ['resourcepacks', 'Resource packs'],
    ['screenshots', 'Screenshots'],
    ['logs', 'Logs'],
  ]
</script>

<section class="section">
  <h2>Java</h2>
  <div class="group">
    <div class="args">
      <label for="jvm">Extra Java arguments</label>
      <p class="desc">Leave empty unless you know you need them. Memory is set under Game</p>
      <textarea id="jvm" class="field" rows="2" spellcheck="false" autocomplete="off" value={settings.jvmArgs} onchange={(e) => store.saveSettings({ jvmArgs: e.currentTarget.value.trim() })}></textarea>
    </div>
  </div>
</section>

<section class="section">
  <h2>Files</h2>
  <div class="group">
    <Row title="Repair" detail={busy ? (store.game.step ?? 'Not while the game is busy or open') : 'Check every file and download broken ones again'}>
      <button type="button" class="btn" disabled={busy} onclick={() => store.act('repair')}>Repair files</button>
    </Row>
    <Row title="Folders">
      {#each folders as [folder, label] (folder)}
        <button type="button" class="btn" onclick={() => store.openFolder(folder)}><Folder size={16} aria-hidden="true" />{label}</button>
      {/each}
    </Row>
  </div>
</section>

<LogViewer />

<style>
  .args { display: grid; gap: 4px; padding: 12px 16px; }
  textarea { width: 100%; margin-top: 4px; }
</style>
