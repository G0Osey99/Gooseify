<script lang="ts">
  import Crash from './home/Crash.svelte'
  import News from './home/News.svelte'
  import PlayPanel from './home/PlayPanel.svelte'
  import Server from './home/Server.svelte'
</script>

<div class="home">
  <div class="column">
    <PlayPanel />
    <Crash />
    <Server />
  </div>
  <div class="column"><News /></div>
</div>

<style>
  .home { display: grid; grid-template-columns: minmax(0, 1fr); gap: 24px; align-items: start; max-width: 800px; margin-inline: auto; }
  .column { display: grid; grid-template-columns: minmax(0, 1fr); gap: 12px; }
  @container page (min-width: 1040px) {
    .home { grid-template-columns: minmax(0, 6fr) minmax(0, 5fr); max-width: 1200px; }
  }
</style>
