import { Match } from '@/types'

// Partida com a diferença entre o relógio do servidor e o local, calculada ao receber
// a partida (ou o evento), como pede o contrato do cronômetro.
export type LiveMatch = Match & { clockOffsetMs: number }

export function withClockOffset(match: Match): LiveMatch {
  return { ...match, clockOffsetMs: Date.parse(match.serverTime) - Date.now() }
}

// O valor exibido sempre vem desta fórmula, nunca de um contador local.
export function elapsedMs(match: LiveMatch, localNow: number = Date.now()): number {
  if (!match.timerRunningSince) return match.timerElapsedMs
  const serverNow = localNow + match.clockOffsetMs
  return Math.max(
    match.timerElapsedMs,
    match.timerElapsedMs + (serverNow - Date.parse(match.timerRunningSince)),
  )
}

// Tempo regulamentar esgotado: só indica, a partida continua e é o dono quem encerra
export function isTimeUp(match: LiveMatch, localNow: number = Date.now()): boolean {
  return match.durationSeconds != null && elapsedMs(match, localNow) > match.durationSeconds * 1000
}

export function formatClock(ms: number): string {
  const totalSeconds = Math.max(0, Math.floor(ms / 1000))
  const minutes = Math.floor(totalSeconds / 60)
  const seconds = totalSeconds % 60
  return `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
}

// Texto do cronômetro para a partida
export function clockLabel(match: LiveMatch, localNow: number = Date.now()): string {
  const elapsed = elapsedMs(match, localNow)
  if (match.durationSeconds != null && elapsed > match.durationSeconds * 1000) {
    return `${formatClock(elapsed)} (+${formatClock(elapsed - match.durationSeconds * 1000)})`
  }
  return formatClock(elapsed)
}
