import { HEATMAP_RAMP } from '../../config/chartColors'

/** Maps a count to a ramp step: 0 → step 0 (no activity), otherwise steps 1–6 by share of the max. */
export function intensityStep(count: number, max: number): number {
  if (count <= 0 || max <= 0) return 0
  return Math.max(1, Math.ceil((count / max) * (HEATMAP_RAMP.length - 1)))
}
