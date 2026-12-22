<script lang="ts">
  interface Props {
    checked: boolean
    label: string
    disabled?: boolean
    onchange: (checked: boolean) => void
  }
  let { checked, label, disabled = false, onchange }: Props = $props()

  function changed(event: Event & { currentTarget: HTMLInputElement }) {
    const next = event.currentTarget.checked
    // The box follows the saved value, not the click: a refused change stays unchanged.
    event.currentTarget.checked = checked
    onchange(next)
  }
</script>

<input type="checkbox" role="switch" aria-label={label} {checked} {disabled} onchange={changed} />

<style>
  input {
    appearance: none;
    -webkit-appearance: none;
    flex: none;
    position: relative;
    width: 34px;
    height: 20px;
    margin: 0;
    border: 1px solid var(--muted);
    border-radius: 10px;
    background: transparent;
    cursor: pointer;
    transition: background-color var(--fast), border-color var(--fast);
  }
  input::after {
    content: '';
    position: absolute;
    top: 3px;
    left: 3px;
    width: 12px;
    height: 12px;
    border-radius: 50%;
    background: var(--soft);
    transition: translate var(--fast), background-color var(--fast);
  }
  input:checked { background: var(--accent); border-color: var(--accent); }
  input:checked::after { translate: 14px 0; background: var(--on-accent); }
  input:disabled { opacity: 0.45; cursor: default; }
</style>
