<script lang="ts">
  let { name }: { name: string } = $props()
</script>

<span aria-hidden="true">{name.charAt(0).toUpperCase()}</span>

<style>
  span { display: grid; place-items: center; flex: none; width: 28px; height: 28px; border-radius: 6px; background: var(--raised); border: 1px solid var(--hairline-strong); font-weight: 600; font-size: 12px; }
</style>
