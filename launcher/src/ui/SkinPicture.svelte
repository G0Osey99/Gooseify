<script lang="ts">
  import { devicePixelRatio } from 'svelte/reactivity/window'
  import type { SkinModel } from '../lib/ipc'
  import { FRAME } from '../lib/logic/skin'
  import { capeSheets, paint, skinSheets } from '../lib/paint'

  interface Props {
    skin: string
    model: SkinModel
    cape?: string | null
    /** Degrees, as in `quads`. */
    yaw?: number
    pitch?: number
    /** Points on the screen for one pixel of the skin. */
    scale: number
  }
  let { skin, model, cape = null, yaw = 0, pitch = 0, scale }: Props = $props()
  let canvas = $state<HTMLCanvasElement>()
  let sheets = $state.raw<{ skin: HTMLCanvasElement[]; cape: HTMLCanvasElement[] | null }>()

  $effect(() => {
    let wanted = true
    // A cape that can't be drawn doesn't keep the skin from showing.
    const cloth = cape ? capeSheets(cape).catch(() => null) : null
    Promise.all([skinSheets(skin), cloth]).then(
      ([skin, cape]) => wanted && (sheets = { skin, cape }),
      () => wanted && (sheets = undefined),
    )
    return () => (wanted = false)
  })

  $effect(() => {
    if (canvas && sheets) paint(canvas, scale * (devicePixelRatio.current ?? 1), sheets.skin, sheets.cape, { model, yaw, pitch })
  })
</script>

<!-- Always beside its name, or in something that has one. -->
<canvas bind:this={canvas} aria-hidden="true" style:width="{FRAME.width * scale}px" style:height="{FRAME.height * scale}px"></canvas>

<style>
  canvas { display: block; }
</style>
