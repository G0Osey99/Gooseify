<script lang="ts">
  import { useStore } from '../../lib/context'
  import type { Settings } from '../../lib/ipc'
  import MemoryField from '../../ui/MemoryField.svelte'
  import Row from '../../ui/Row.svelte'
  import Segmented from '../../ui/Segmented.svelte'
  import Switch from '../../ui/Switch.svelte'

  const store = useStore()
  const settings = $derived(store.settings!)
  const after: { value: Settings['afterLaunch']; label: string }[] = [
    { value: 'keep', label: 'Stay open' },
    { value: 'hide', label: 'Hide' },
    { value: 'quit', label: 'Quit' },
  ]

  function size(key: 'width' | 'height', input: HTMLInputElement) {
    const least = key === 'width' ? 640 : 360
    const next = Math.min(7680, Math.max(least, Math.round(Number(input.value) || settings[key])))
    input.value = String(next)
    void store.saveSettings({ [key]: next })
  }
</script>

<section class="section">
  <h2>Performance</h2>
  <div class="group"><MemoryField /></div>
</section>

<section class="section">
  <h2>Window</h2>
  <div class="group">
    <Row title="Size" detail={settings.fullscreen ? 'Used when you leave full screen' : 'When the game opens'}>
      <input class="field" type="number" aria-label="Width" min="640" max="7680" value={settings.width} onchange={(e) => size('width', e.currentTarget)} />
      <span class="muted" aria-hidden="true">×</span>
      <input class="field" type="number" aria-label="Height" min="360" max="7680" value={settings.height} onchange={(e) => size('height', e.currentTarget)} />
    </Row>
    <Row title="Full screen" detail="Start the game filling the screen">
      <Switch label="Full screen" checked={settings.fullscreen} onchange={(fullscreen) => store.saveSettings({ fullscreen })} />
    </Row>
  </div>
</section>

<section class="section">
  <h2>Launcher</h2>
  <div class="group">
    <Row title="After the game opens" detail="What this window does">
      <Segmented legend="After the game opens" value={settings.afterLaunch} options={after} onchange={(afterLaunch) => store.saveSettings({ afterLaunch })} />
    </Row>
    <Row title="Reduce motion" detail="Turn off animation in the launcher">
      <Switch label="Reduce motion" checked={settings.reduceMotion} onchange={(reduceMotion) => store.saveSettings({ reduceMotion })} />
    </Row>
  </div>
</section>

<style>
  input[type='number'] { width: 88px; }
</style>
