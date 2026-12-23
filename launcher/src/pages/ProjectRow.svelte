<script lang="ts">
  import ExternalLink from '@lucide/svelte/icons/external-link'
  import Plus from '@lucide/svelte/icons/plus'
  import { useStore } from '../lib/context'
  import type { Project, ProjectKind } from '../lib/ipc'
  import { builtIn, formatDownloads } from '../lib/logic/browse'
  import Picture from '../ui/Picture.svelte'
  import Progress from '../ui/Progress.svelte'

  let { kind, project, onadded }: { kind: ProjectKind; project: Project; onadded: () => void } = $props()
  const store = useStore()
  const adding = $derived(project.id in store.adding)
  const ours = $derived(builtIn(kind, project))

  async function add() {
    if (await store.add(kind, project)) onadded()
  }
</script>

<li>
  <Picture src={project.icon} name={project.name} />
  <div class="text">
    <p class="name">{project.name}</p>
    {#if project.description}<p class="desc about">{project.description}</p>{/if}
    <p class="desc muted">{project.author} · {formatDownloads(project.downloads)} downloads</p>
    {#if ours}<p class="desc ours">Gooseify has its own, called {ours}</p>{/if}
  </div>
  <div class="actions">
    <button type="button" class="btn icon" aria-label="Open the page for {project.name}" title="Open its page" onclick={() => store.openUrl(project.url)}>
      <ExternalLink size={16} aria-hidden="true" />
    </button>
    <div class="state">
      {#if adding}
        <Progress value={store.adding[project.id]} label="Adding {project.name}" />
      {:else if project.standing === 'new'}
        <button type="button" class="btn" aria-label="Add {project.name}" onclick={add}><Plus size={16} aria-hidden="true" />Add</button>
      {:else}
        <span class="desc muted">{project.standing === 'included' ? 'Included' : 'Installed'}</span>
      {/if}
    </div>
  </div>
</li>

<style>
  li { display: flex; align-items: flex-start; gap: 16px; padding: 12px 16px; }
  .text { flex: 1; min-width: 0; overflow-wrap: anywhere; }
  .name { font-weight: 600; }
  .about { display: -webkit-box; -webkit-box-orient: vertical; -webkit-line-clamp: 2; line-clamp: 2; overflow: hidden; margin: 2px 0; }
  .ours { color: var(--caution); }
  .actions { display: flex; align-items: center; align-self: center; gap: 8px; }
  .state { display: grid; justify-items: end; width: 76px; }
  .state > :global(.bar) { width: 100%; }
</style>
