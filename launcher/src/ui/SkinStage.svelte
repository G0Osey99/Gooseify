<script lang="ts">
  import Rotate from '@lucide/svelte/icons/rotate-cw'
  import { cubicOut } from 'svelte/easing'
  import { prefersReducedMotion, Tween } from 'svelte/motion'
  import { useStore } from '../lib/context'
  import type { SkinModel } from '../lib/ipc'
  import { facing } from '../lib/logic/skin'
  import SkinPicture from './SkinPicture.svelte'

  let { skin, model, cape, name }: { skin: string; model: SkinModel; cape: string | null; name: string } = $props()
  const store = useStore()
  const START = 30
  const STEEPEST = 35

  const yaw = new Tween(START, { duration: 200, easing: cubicOut })
  let pitch = $state(12)
  /** Where the pointer was last, while it holds the player. */
  let held = $state.raw<{ x: number; y: number } | null>(null)
  const around = $derived(((Math.round(yaw.target) % 360) + 360) % 360)
  const still = $derived(prefersReducedMotion.current || store.settings?.reduceMotion)

  const turn = (to: number, slowly = false) => yaw.set(to, { duration: slowly && !still ? 200 : 0 })

  function drag(event: PointerEvent) {
    if (!held) return
    void turn(yaw.target + (event.clientX - held.x) * 0.7)
    pitch = Math.max(-STEEPEST, Math.min(STEEPEST, pitch + (event.clientY - held.y) * 0.4))
    held = { x: event.clientX, y: event.clientY }
  }

  function hold(event: PointerEvent & { currentTarget: HTMLElement }) {
    if (event.button !== 0) return
    event.currentTarget.setPointerCapture(event.pointerId)
    held = { x: event.clientX, y: event.clientY }
  }
</script>

<div class="stage">
  <label class={{ held: held !== null }} onpointerdown={hold} onpointermove={drag} onlostpointercapture={() => (held = null)}>
    <span class="sr-only">Turn {name}</span>
    <input
      class="sr-only" type="range" min="0" max="345" step="15" value={around} aria-valuetext={facing(around)}
      oninput={(e) => turn(Number(e.currentTarget.value))}
    />
    <SkinPicture {skin} {model} {cape} yaw={yaw.current} {pitch} scale={8} />
  </label>
  <button type="button" class="btn icon" aria-label="Turn round" title="Turn round" onclick={() => turn(yaw.target + 180, true)}>
    <Rotate size={16} aria-hidden="true" />
  </button>
</div>

<style>
  .stage { position: relative; }
  label { display: grid; justify-items: center; padding: 8px 0; border-radius: var(--radius-panel); cursor: grab; touch-action: none; }
  label:has(:focus-visible) { outline: 2px solid var(--accent); outline-offset: -2px; }
  .held { cursor: grabbing; }
  .btn { position: absolute; top: 8px; right: 8px; }
</style>
