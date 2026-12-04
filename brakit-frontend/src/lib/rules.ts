import { TiebreakMode, Tournament, TournamentRules, TournamentStatus } from '@/types'

export const tournamentStatusLabel: Record<TournamentStatus, string> = {
  SCHEDULED: 'Agendado',
  IN_PROGRESS: 'Em andamento',
  FINISHED: 'Encerrado',
}

// Estado dos campos de regras nos formulários (tudo como texto, a duração em minutos)
export interface RulesForm {
  pointsPerWin: string
  forfeitWinnerScore: string
  forfeitLoserScore: string
  tiebreakMode: TiebreakMode
  matchDurationMinutes: string
}

// Padrões do backend (RF02.4)
export const DEFAULT_RULES_FORM: RulesForm = {
  pointsPerWin: '3',
  forfeitWinnerScore: '3',
  forfeitLoserScore: '0',
  tiebreakMode: 'AUTOMATIC',
  matchDurationMinutes: '5',
}

export function rulesToForm(t: Tournament): RulesForm {
  return {
    pointsPerWin: String(t.pointsPerWin),
    forfeitWinnerScore: String(t.forfeitWinnerScore),
    forfeitLoserScore: String(t.forfeitLoserScore),
    tiebreakMode: t.tiebreakMode,
    matchDurationMinutes: String(t.matchDurationSeconds / 60),
  }
}

export function formToRules(form: RulesForm): Required<Omit<TournamentRules, 'format'>> {
  return {
    pointsPerWin: Number(form.pointsPerWin),
    forfeitWinnerScore: Number(form.forfeitWinnerScore),
    forfeitLoserScore: Number(form.forfeitLoserScore),
    tiebreakMode: form.tiebreakMode,
    matchDurationSeconds: Math.round(Number(form.matchDurationMinutes) * 60),
  }
}

// Mesmas regras do backend, para avisar antes de enviar
export function validateRules(form: RulesForm): string | null {
  const r = formToRules(form)
  if (!Number.isInteger(r.pointsPerWin) || r.pointsPerWin <= 0) {
    return 'Pontos por vitória deve ser um inteiro maior que 0.'
  }
  if (!Number.isInteger(r.forfeitWinnerScore) || r.forfeitWinnerScore < 0) {
    return 'Placar do vencedor no W.O. deve ser um inteiro maior ou igual a 0.'
  }
  if (!Number.isInteger(r.forfeitLoserScore) || r.forfeitLoserScore < 0) {
    return 'Placar do perdedor no W.O. deve ser um inteiro maior ou igual a 0.'
  }
  if (r.forfeitWinnerScore <= r.forfeitLoserScore) {
    return 'No W.O., o placar do vencedor deve ser maior que o do perdedor.'
  }
  if (!Number.isFinite(r.matchDurationSeconds) || r.matchDurationSeconds <= 0) {
    return 'A duração da partida deve ser maior que 0.'
  }
  return null
}

export const tiebreakLabel: Record<TiebreakMode, string> = {
  AUTOMATIC: 'Automático (prorrogação com morte súbita)',
  MANUAL: 'Manual (os donos decidem)',
}
