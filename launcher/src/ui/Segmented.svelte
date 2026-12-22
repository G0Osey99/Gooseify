<script lang="ts" generics="T extends string">
  interface Props {
    legend: string
    value: T
    options: { value: T; label: string }[]
    onchange: (value: T) => void
  }
  let { legend, value, options, onchange }: Props = $props()
  const name = $props.id()
</script>

<fieldset>
  <legend class="sr-only">{legend}</legend>
  {#each options as option (option.value)}
    <label>
      <input
        type="radio"
        class="sr-only"
        {name}
        value={option.value}
        checked={option.value === value}
        onchange={() => onchange(option.value)}
      />
      <span>{option.label}</span>
    </label>
  {/each}
</fieldset>

<style>
  fieldset { display: inline-flex; flex: none; gap: 2px; margin: 0; padding: 2px; border: 0; border-radius: var(--radius); background: var(--window); }
  span { display: block; padding: 4px 12px; border-radius: 6px; color: var(--soft); cursor: pointer; white-space: nowrap; transition: background-color var(--fast), color var(--fast); }
  span:hover { color: var(--text); }
  input:checked + span { background: var(--raised); color: var(--text); }
  input:focus-visible + span { outline: 2px solid var(--accent); outline-offset: 0; }
</style>
