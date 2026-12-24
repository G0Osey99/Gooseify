<script lang="ts">
  import Check from '@lucide/svelte/icons/check'
  import ChevronsUpDown from '@lucide/svelte/icons/chevrons-up-down'
  import LogIn from '@lucide/svelte/icons/log-in'
  import Plus from '@lucide/svelte/icons/plus'
  import Trash2 from '@lucide/svelte/icons/trash-2'
  import { useStore } from '../lib/context'
  import Head from './Head.svelte'

  const store = useStore()
  let menu = $state<HTMLElement>()
  let removing = $state<string | null>(null)

  function add() {
    menu?.hidePopover()
    void store.login()
  }

  function select(uuid: string) {
    menu?.hidePopover()
    void store.selectAccount(uuid)
  }

  function remove(uuid: string) {
    removing = null
    if (store.accounts.length === 1) menu?.hidePopover()
    void store.removeAccount(uuid)
  }
</script>

{#if store.account}
  <button type="button" class="current" popovertarget="accounts">
    <Head name={store.account.name} />
    <span class="who">
      <span class="name">{store.account.name}</span>
      <span class={['desc', { expired: store.account.expired }]}>{store.account.expired ? 'Sign in again' : 'Microsoft account'}</span>
    </span>
    <ChevronsUpDown size={16} aria-hidden="true" />
  </button>
{:else}
  <button type="button" class="current" onclick={() => store.login()}>
    <LogIn size={16} aria-hidden="true" />
    <span class="who">Sign in</span>
  </button>
{/if}

<div id="accounts" popover="auto" bind:this={menu} role="group" aria-label="Accounts" ontoggle={() => (removing = null)}>
  <ul class="list">
    {#each store.accounts as account (account.uuid)}
      <li class={{ asking: removing === account.uuid }}>
        {#if removing === account.uuid}
          <span class="question">Remove {account.name}?</span>
          <button type="button" class="btn danger" onclick={() => remove(account.uuid)}>Remove</button>
          <button type="button" class="btn plain" onclick={() => (removing = null)}>Keep</button>
        {:else}
          <button type="button" class="pick" aria-current={account.active || undefined} onclick={() => select(account.uuid)}>
            <Head name={account.name} />
            <span class="who">
              <span class="name">{account.name}</span>
              {#if account.expired}<span class="desc expired">Sign-in expired</span>{/if}
            </span>
            {#if account.active}<Check size={16} aria-label="In use" />{/if}
          </button>
          <button type="button" class="btn icon" aria-label="Remove {account.name}" title="Remove" onclick={() => (removing = account.uuid)}>
            <Trash2 size={16} aria-hidden="true" />
          </button>
        {/if}
      </li>
      {#if account.expired}
        <li><button type="button" class="btn wide" onclick={add}>Sign in again</button></li>
      {/if}
    {/each}
  </ul>
  <button type="button" class="btn plain wide" onclick={add}><Plus size={16} aria-hidden="true" />Add account</button>
  {#if store.game.phase === 'running'}
    <p class="desc note">The open game keeps its account. Switch it from the game’s main menu</p>
  {/if}
</div>

<style>
  .current, .pick { display: flex; align-items: center; gap: 8px; min-width: 0; padding: 8px; border: 0; border-radius: var(--radius); background: transparent; text-align: left; cursor: pointer; }
  .current { width: 100%; height: 48px; }
  .current:hover, .pick:hover { background: var(--card); }
  .current :global(> svg) { flex: none; color: var(--muted); }
  .who { display: grid; flex: 1; min-width: 0; line-height: 1.3; }
  .name { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-weight: 600; }
  .expired { color: var(--caution); }
  [popover] { position: fixed; inset: auto auto 64px 8px; width: 264px; margin: 0; padding: 4px; border: 1px solid var(--hairline-strong); border-radius: var(--radius-panel); background: var(--card); color: var(--text); }
  li { display: flex; align-items: center; gap: 4px; }
  .asking { flex-wrap: wrap; padding: 4px; }
  .question { width: 100%; padding: 4px; font-weight: 600; overflow-wrap: anywhere; }
  .danger { color: var(--bad); }
  .note { padding: 8px; border-top: 1px solid var(--hairline); margin-top: 4px; }
  .pick { flex: 1; }
  .pick:hover { background: var(--raised); }
  .pick :global(> svg) { color: var(--accent); }
  .wide { width: 100%; justify-content: flex-start; margin-top: 4px; }
</style>
