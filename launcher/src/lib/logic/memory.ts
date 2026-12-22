import { formatGb } from './format'

export const STEP_MB = 512
const MIN_MB = 1024
const MAX_MB = 16384
/** Left to the system and other programs. */
const RESERVE_MB = 2048

export function memoryBounds(totalMb: number): { min: number; max: number } {
  const usable = Math.floor((totalMb - RESERVE_MB) / STEP_MB) * STEP_MB
  return { min: MIN_MB, max: Math.min(MAX_MB, Math.max(MIN_MB, usable)) }
}

/** 1.8.9 with speed mods needs little; more than 4 GB only lengthens the pauses. */
export function recommendMemory(totalMb: number): number {
  const wanted = totalMb >= 15_000 ? 4096 : totalMb >= 7_500 ? 3072 : 2048
  return Math.min(wanted, memoryBounds(totalMb).max)
}

export function memoryMarks(totalMb: number): number[] {
  const { min, max } = memoryBounds(totalMb)
  const every = max > 8192 ? 4096 : max > 4096 ? 2048 : 1024
  const marks = [min]
  for (let mb = every; mb <= max; mb += every) if (mb > min) marks.push(mb)
  return marks
}

export interface MemoryAdvice {
  tone: 'ok' | 'caution'
  text: string
}

export function memoryAdvice(mb: number, totalMb: number): MemoryAdvice {
  const best = recommendMemory(totalMb)
  if (mb > totalMb / 2) return { tone: 'caution', text: 'Leaves little for the rest of your computer' }
  if (mb < 2048 && best >= 2048) return { tone: 'caution', text: 'Low, the game may stutter or close' }
  if (mb === best) return { tone: 'ok', text: 'Recommended for this computer' }
  if (mb > 6144) return { tone: 'caution', text: '1.8.9 rarely needs this much, and pauses can get longer' }
  return { tone: 'ok', text: `${formatGb(best)} is recommended` }
}
