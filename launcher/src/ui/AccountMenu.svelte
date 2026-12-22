<script lang="ts">
  import Check from '@lucide/svelte/icons/check'
  import ChevronsUpDown from '@lucide/svelte/icons/chevrons-up-down'
  import LogIn from '@lucide/svelte/icons/log-in'
  import LogOut from '@lucide/svelte/icons/log-out'
  import Plus from '@lucide/svelte/icons/plus'
  import { useStore } from '../lib/context'
  import Head from './Head.svelte'

  const store = useStore()
  let menu = $state<HTMLElement>()

  function add() {
    menu?.hidePopover()
    void store.login()
  }

  function select(uuid: string) {
    menu?.hidePopover()
    void store.selectAccount(uuid)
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

<div id="accounts" popover="auto" bind:this={menu} role="group" aria-label="Accounts">
  <ul class="list">
    {#each store.accounts as account (account.uuid)}
      <li>
        <button type="button" class="pick" aria-current={account.active || undefined} onclick={() => select(account.uuid)}>
          <Head name={account.name} />
          <span class="who">
            <span class="name">{account.name}</span>
            {#if account.expired}<span class="desc expired">Sign-in expired</span>{/if}
          </span>
          {#if account.active}<Check size={16} aria-label="In use" />{/if}
        </button>
        <button type="button" class="btn icon" aria-label="Sign out {account.name}" title="Sign out" onclick={() => store.removeAccount(account.uuid)}>
          <LogOut size={16} aria-hidden="true" />
        </button>
      </li>
      {#if account.expired}
        <li><button type="button" class="btn wide" onclick={add}>Sign in again</button></li>
      {/if}
    {/each}
  </ul>
  <button type="button" class="btn plain wide" onclick={add}><Plus size={16} aria-hidden="true" />Add account</button>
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
  .pick { flex: 1; }
  .pick:hover { background: var(--raised); }
  .pick :global(> svg) { color: var(--accent); }
  .wide { width: 100%; justify-content: flex-start; margin-top: 4px; }
</style>
