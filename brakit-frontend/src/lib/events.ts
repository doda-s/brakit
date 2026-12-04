import { EventSource } from 'eventsource'
import { API_URL } from '@/lib/api'
import { Match, Tournament } from '@/types'

export interface TournamentEventHandlers {
  // Dispara na primeira conexão e a cada reconexão: recarregue chave e ranking,
  // pois eventos perdidos durante a queda não são reenviados.
  onOpen: () => void
  onDisconnect: () => void
  onMatchUpdated: (match: Match) => void
  // Chave gerada/reiniciada ou time criado, renomeado ou excluído
  onBracketChanged: () => void
  onTournamentUpdated: (tournament: Tournament) => void
  // O servidor encerrou o stream (torneio privado/deletado ou co-dono removido)
  onUnavailable: () => void
}

// O EventSource nativo não envia Authorization, então usamos o pacote `eventsource`
// com um fetch próprio. Ele roda de novo a cada reconexão e lê o token atual.
export function subscribeToTournament(
  tournamentId: string | number,
  handlers: TournamentEventHandlers,
): () => void {
  const source = new EventSource(`${API_URL}/tournaments/${tournamentId}/events`, {
    fetch: (input, init) => {
      const token = localStorage.getItem('auth_token')
      return fetch(input, {
        ...init,
        headers: {
          ...init?.headers,
          ...(token ? { Authorization: `Bearer ${token}` } : {}),
        },
      })
    },
  })

  const parse = <T>(event: MessageEvent): T | null => {
    try {
      return JSON.parse(event.data) as T
    } catch {
      return null
    }
  }

  source.addEventListener('open', () => handlers.onOpen())

  source.addEventListener('error', (event) => {
    // 404/401/403 na (re)conexão: o pacote não tenta de novo
    const code = (event as { code?: number }).code
    if (code === 404 || code === 401 || code === 403) {
      source.close()
      handlers.onUnavailable()
      return
    }
    handlers.onDisconnect()
  })

  source.addEventListener('match-updated', (event) => {
    const match = parse<Match>(event)
    if (match) handlers.onMatchUpdated(match)
  })

  source.addEventListener('bracket-changed', () => handlers.onBracketChanged())

  source.addEventListener('tournament-updated', (event) => {
    const tournament = parse<Tournament>(event)
    if (tournament) handlers.onTournamentUpdated(tournament)
  })

  return () => source.close()
}
