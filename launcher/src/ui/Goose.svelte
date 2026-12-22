<script lang="ts">
  /** The mark, as in assets/icon/goose.svg. */
  let { size = 24, strokeWidth = 1.9, label }: { size?: number; strokeWidth?: number; label?: string } = $props()
</script>

<svg
  width={size}
  height={size}
  viewBox="0 0 24 24"
  fill="none"
  stroke="currentColor"
  stroke-width={strokeWidth}
  stroke-linecap="round"
  stroke-linejoin="round"
  role={label ? 'img' : undefined}
  aria-label={label}
  aria-hidden={label ? undefined : 'true'}
>
  <path
    d="M12.4 12.6C13.4 9.8 11.8 8 11.8 5a2.9 2.9 0 0 1 5.6-1.1L21 5.6 17.4 6.8C17.2 9 18.6 10.6 18.8 13.4 19.2 17.6 17 20.5 13 20.5H9.6C5.6 20.5 3 18.2 2.2 13.8 5.6 15.4 10.6 15.6 12.4 12.6Z"
  />
  <path d="M9.8 20.5v2M13.8 20.5v2" />
  <path d="M14.6 5h.01" />
</svg>
