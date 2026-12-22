<script lang="ts">
  interface Props {
    /** 0 to 1, or null when the length isn't known. */
    value: number | null
    label: string
  }
  let { value, label }: Props = $props()
  const percent = $derived(value === null ? undefined : Math.floor(value * 100))
</script>

<div class="bar" role="progressbar" aria-label={label} aria-valuemin="0" aria-valuemax="100" aria-valuenow={percent}>
  <div class={{ unknown: value === null }} style:width={percent === undefined ? null : `${percent}%`}></div>
</div>

<style>
  .bar { height: 4px; overflow: hidden; border-radius: 2px; background: var(--raised); }
  .bar div { height: 100%; background: var(--accent); transition: width 200ms var(--ease); }
  .bar .unknown { width: 30%; animation: slide 1.4s ease-in-out infinite; }
  @keyframes slide { from { translate: -100% 0; } to { translate: 340% 0; } }
</style>
