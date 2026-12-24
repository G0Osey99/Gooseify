<script lang="ts">
  import ExternalLink from '@lucide/svelte/icons/external-link'
  import { useStore } from '../../lib/context'
  import { CREDITS, DISCORD_URL, LICENCES_URL, REPO_URL } from '../../lib/credits'
  import Row from '../../ui/Row.svelte'

  const store = useStore()
  const system = $derived.by(() => {
    const info = store.info
    if (!info) return ''
    const os = { macos: 'macOS', windows: 'Windows', linux: 'Linux' }[info.os]
    return `${os}, ${info.arch}`
  })
  const mods = $derived(store.mods.filter((m) => m.kind !== 'user' && m.url))
  const credits = $derived([...CREDITS, ...mods.map((m) => ({ name: m.name, license: m.license, url: m.url! }))])
</script>

<section class="section">
  <h2>Gooseify</h2>
  <div class="group">
    <Row title="Launcher {store.info?.version ?? ''}" detail={system} />
    <Row title="Not affiliated with Mojang, Microsoft or Hypixel" detail="Minecraft is a trademark of Microsoft. Gooseify is released under the MIT licence" />
    <Row title="Help" detail="Ask on Discord, or report a problem on GitHub if you have an account there">
      <button type="button" class="btn" onclick={() => store.openUrl(DISCORD_URL)}><ExternalLink size={16} aria-hidden="true" />Discord</button>
      <button type="button" class="btn" onclick={() => store.openUrl(`${REPO_URL}/issues`)}><ExternalLink size={16} aria-hidden="true" />Report a problem</button>
    </Row>
    <Row title="Source code" detail="All of our code, and the licences of everything inside the launcher">
      <button type="button" class="btn" onclick={() => store.openUrl(REPO_URL)}><ExternalLink size={16} aria-hidden="true" />GitHub</button>
      <button type="button" class="btn" onclick={() => store.openUrl(LICENCES_URL)}><ExternalLink size={16} aria-hidden="true" />Licences</button>
    </Row>
  </div>
</section>

<section class="section">
  <h2>Made with</h2>
  <ul class="group">
    {#each credits as credit (credit.url)}
      <li>
        <button type="button" onclick={() => store.openUrl(credit.url)}>
          <span>{credit.name}</span>
          <span class="desc">{credit.license}</span>
          <ExternalLink size={14} aria-hidden="true" />
        </button>
      </li>
    {/each}
  </ul>
</section>

<style>
  li button { display: flex; align-items: center; gap: 12px; width: 100%; min-height: 40px; padding: 8px 16px; border: 0; background: transparent; text-align: left; cursor: pointer; }
  li button span:first-child { flex: 1; }
  li button :global(svg) { flex: none; color: var(--muted); }
  li button:hover { background: var(--raised); }
  li button:focus-visible { outline-offset: -2px; }
</style>
