<script lang="ts">
  interface Props {
    src: string | null
    name: string
  }
  let { src, name }: Props = $props()
  let broken = $state(false)
</script>

<!-- Beside its name, so it says nothing by itself. -->
{#if src && !broken}
  <img {src} alt="" width="40" height="40" loading="lazy" decoding="async" referrerpolicy="no-referrer" onerror={() => (broken = true)} />
{:else}
  <span aria-hidden="true">{name.charAt(0).toUpperCase()}</span>
{/if}

<style>
  img, span { flex: none; width: 40px; height: 40px; border-radius: var(--radius); background: var(--raised); }
  img { object-fit: cover; }
  span { display: grid; place-items: center; color: var(--soft); font-weight: 600; }
</style>
