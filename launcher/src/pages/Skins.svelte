<script lang="ts">
  import Pencil from '@lucide/svelte/icons/pencil'
  import Plus from '@lucide/svelte/icons/plus'
  import Trash from '@lucide/svelte/icons/trash-2'
  import { tick, untrack } from 'svelte'
  import { useStore } from '../lib/context'
  import type { SavedSkin, SkinModel } from '../lib/ipc'
  import Segmented from '../ui/Segmented.svelte'
  import SkinPicture from '../ui/SkinPicture.svelte'
  import SkinStage from '../ui/SkinStage.svelte'
  import Switch from '../ui/Switch.svelte'

  const MODELS: { value: SkinModel; label: string }[] = [{ value: 'classic', label: 'Classic' }, { value: 'slim', label: 'Slim' }]

  const store = useStore()
  const wardrobe = store.wardrobe
  const { worn, shown, obstacle, saved, ready, changing } = $derived(wardrobe)
  const loading = $derived(!worn && !obstacle)
  /** The worn skin while it isn't one of the saved ones. */
  const unsaved = $derived(worn?.skin && !saved.some((s) => s.id === worn.skin?.saved) ? worn.skin : null)
  const picture = $derived(shown ?? unsaved)
  const title = $derived(shown?.name ?? (unsaved ? 'The skin you wear' : ''))
  const wearing = $derived(shown ? worn?.skin?.saved === shown.id && worn.skin.model === shown.model : unsaved !== null)
  const cape = $derived(worn?.capes.find((c) => c.active)?.image ?? null)

  let doing = $state<'renaming' | 'deleting' | null>(null)
  let name = $state('')
  let about = $state<HTMLElement>()
  let yours = $state<HTMLElement>()

  // Another account, or the same one signed in again.
  const who = $derived(`${store.account?.uuid} ${store.account?.expired} ${store.signIns}`)
  $effect(() => {
    void who
    untrack(() => void wardrobe.open())
  })

  // A question about one skin isn't one about the next.
  $effect(() => {
    void shown?.id
    doing = null
  })

  /** What was pressed is gone once this shows something else, so the keyboard goes on from what took its place. */
  async function show(next: typeof doing) {
    name = shown?.name ?? ''
    doing = next
    await tick()
    if (next === 'renaming') about?.querySelector('input')?.select()
    else about?.querySelector<HTMLElement>(next ? '.plain' : 'button')?.focus()
  }

  async function remove(skin: SavedSkin) {
    if (!(await wardrobe.remove(skin))) return
    await tick()
    const next = yours?.querySelector<HTMLElement>('.tile[aria-pressed="true"]') ?? yours?.querySelector('h2')
    next?.focus()
  }

  async function renamed(event: SubmitEvent) {
    event.preventDefault()
    if (!shown || !name.trim()) return
    if (name.trim() === shown.name || (await wardrobe.rename(shown, name.trim()))) await show(null)
  }

  function act() {
    if (obstacle?.action === 'signin') void store.login()
    else void wardrobe.loadLook()
  }
</script>

<div class="skins">
  <header>
    <div>
      <h1>Skins</h1>
      <p class="desc">Kept on this computer, put on with a click</p>
    </div>
    <button type="button" class="btn" onclick={() => store.choose('skin')}><Plus size={16} aria-hidden="true" />Add a file</button>
  </header>

  {#if obstacle}
    <section class="obstacle stripe" data-tone={obstacle.tone} role="status">
      <div class="text">
        <h2>{obstacle.title}</h2>
        <p class="desc">{obstacle.detail}</p>
      </div>
      {#if obstacle.action}
        <button type="button" class="btn" onclick={act}>{obstacle.action === 'signin' ? 'Sign in' : 'Try again'}</button>
      {/if}
    </section>
  {/if}

  <div class="columns">
    <section class="fitting group" aria-label="The chosen skin" aria-busy={loading || changing}>
      {#if picture?.image}
        <SkinStage skin={picture.image} model={picture.model} {cape} name={title} />
      {:else}
        <div class="nothing desc">
          {#if loading}<p role="status">Asking Minecraft what you wear</p>
          {:else if unsaved}<p>The picture of your skin didn't come. Open this page again in a minute</p>
          {:else if worn}<p>This account wears Minecraft's own skin</p>
          {:else}<p>A skin you add shows here</p>{/if}
        </div>
      {/if}

      {#if picture}
        <div class="about" bind:this={about}>
          {#if shown && doing === 'renaming'}
            <form onsubmit={renamed}>
              <label class="sr-only" for="skin-name">Name</label>
              <input
                id="skin-name" class="field" maxlength="40" autocomplete="off" spellcheck="false" bind:value={name}
                onkeydown={(e) => e.key === 'Escape' && !e.isComposing && show(null)}
              />
              <button type="submit" class="btn" disabled={!name.trim()}>Save</button>
            </form>
          {:else if shown && doing === 'deleting'}
            <p class="name">Delete {shown.name}?</p>
            <div class="buttons">
              <button type="button" class="btn danger" onclick={() => remove(shown)}>Delete</button>
              <button type="button" class="btn plain" onclick={() => show(null)}>Keep</button>
            </div>
          {:else}
            <div class="title">
              <h2 class="name">{title}</h2>
              {#if shown}
                <button type="button" class="btn icon" aria-label="Rename {shown.name}" title="Rename" onclick={() => show('renaming')}><Pencil size={16} aria-hidden="true" /></button>
                <button type="button" class="btn icon" aria-label="Delete {shown.name}" title="Delete" onclick={() => show('deleting')}><Trash size={16} aria-hidden="true" /></button>
              {/if}
            </div>
          {/if}

          {#if shown}
            <div class="model">
              <span aria-hidden="true">Arms</span>
              <Segmented legend="Arms" value={shown.model} options={MODELS} onchange={(model) => wardrobe.setModel(shown, model)} />
            </div>
            <button type="button" class="btn primary" disabled={wearing || !ready} onclick={() => wardrobe.wear(shown)}>
              {wearing ? 'Worn now' : 'Wear'}
            </button>
          {:else}
            <p class="desc">{picture.model === 'slim' ? 'Slim' : 'Classic'} arms. When you put on another, this one is saved for you</p>
            <button type="button" class="btn primary" disabled={!ready} onclick={() => wardrobe.saveWorn()}>Save this skin</button>
          {/if}
          {#if wearing}
            <button type="button" class="btn plain" disabled={!ready} onclick={() => wardrobe.takeOff()}>Use Minecraft's own skin</button>
          {/if}
        </div>
      {/if}
    </section>

    <div class="rest">
      <section class="section" bind:this={yours}>
        <h2 tabindex="-1">Your skins</h2>
        {#if saved.length > 0 || unsaved}
          <ul class="tiles">
            {#if unsaved}
              {@render tile(null, 'Worn now', unsaved.image, unsaved.model, 'Not saved yet')}
            {/if}
            {#each saved as skin (skin.id)}
              {@render tile(skin.id, skin.name, skin.image, skin.model, skin.id === worn?.skin?.saved ? 'Worn now' : '')}
            {/each}
          </ul>
        {:else}
          <p class="empty desc">Add a .png of a skin, or drop one on the window</p>
        {/if}
      </section>

      {#if worn}
        <section class="section">
          <h2>Capes</h2>
          {#if worn.capes.length > 0}
            <ul class="group">
              {#each worn.capes as item (item.id)}
                <li class="cape">
                  <span class="cloth" style:background-image={item.image ? `url("${item.image}")` : null}></span>
                  <span class="name">{item.name}</span>
                  <Switch label="{item.name} cape" checked={item.active} disabled={!ready} onchange={(on) => wardrobe.wearCape(item, on)} />
                </li>
              {/each}
            </ul>
          {:else}
            <p class="empty desc">Capes that Minecraft gave {store.account?.name} show here. There are none yet</p>
          {/if}
        </section>
      {/if}
    </div>
  </div>
</div>

{#snippet tile(id: string | null, name: string, image: string | null, model: SkinModel, note: string)}
  <li>
    <button type="button" class="tile" aria-pressed={id === (shown?.id ?? null)} onclick={() => (wardrobe.chosen = id)}>
      {#if image}<SkinPicture skin={image} {model} scale={3} />{:else}<span class="blank"></span>{/if}
      <span class="label">{name}</span>
      <span class="desc">{note || (model === 'slim' ? 'Slim' : 'Classic')}</span>
    </button>
  </li>
{/snippet}

<style>
  .skins { display: grid; grid-template-columns: minmax(0, 1fr); gap: 24px; max-width: 800px; margin-inline: auto; }
  header { display: flex; align-items: flex-start; justify-content: space-between; flex-wrap: wrap; gap: 12px; }
  header p { margin-top: 4px; }
  .obstacle { display: flex; align-items: center; flex-wrap: wrap; gap: 8px 16px; padding: 12px 16px 12px 24px; border: 1px solid var(--hairline); border-radius: var(--radius-panel); background: var(--card); }
  .text { flex: 1 1 280px; min-width: 0; overflow-wrap: anywhere; }

  .columns { display: grid; grid-template-columns: 240px minmax(0, 1fr); gap: 24px; align-items: start; }
  .rest { display: grid; grid-template-columns: minmax(0, 1fr); gap: 24px; }
  .nothing { display: grid; place-items: center; min-height: 304px; padding: 24px; text-align: center; }
  .about { display: grid; grid-template-columns: minmax(0, 1fr); gap: 8px; padding: 12px; }
  .title, form, .buttons, .model { display: flex; align-items: center; gap: 4px; min-height: 32px; }
  .name { flex: 1; min-width: 0; overflow-wrap: anywhere; font-weight: 600; }
  form .field { flex: 1; }
  .model { justify-content: space-between; }
  .danger { color: var(--bad); }

  .tiles { display: grid; grid-template-columns: repeat(auto-fill, minmax(128px, 1fr)); gap: 8px; list-style: none; }
  .tile { display: grid; justify-items: center; width: 100%; padding: 12px 8px 8px; border: 1px solid var(--hairline); border-radius: var(--radius-panel); background: var(--card); cursor: pointer; transition: background-color var(--fast), border-color var(--fast); }
  .tile:hover { background: var(--raised); }
  .tile[aria-pressed='true'] { border-color: var(--accent); }
  .blank { width: 60px; height: 108px; }
  .label { max-width: 100%; margin-top: 8px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-weight: 600; }

  .cape { display: flex; align-items: center; gap: 16px; padding: 12px 16px; }
  /* The outside of a cape is 10 by 16 of the 64 by 32 in its picture, one in from the corner. */
  .cloth { flex: none; width: 20px; height: 32px; border-radius: 2px; background: var(--raised) -2px -2px / 128px 64px no-repeat; image-rendering: pixelated; }
  .empty { padding: 16px; border: 1px dashed var(--hairline-strong); border-radius: var(--radius-panel); }

  @container page (max-width: 520px) {
    .columns { grid-template-columns: minmax(0, 1fr); }
  }
</style>
