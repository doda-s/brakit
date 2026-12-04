import { useCallback, useEffect, useRef, useState } from 'react'
import axios from 'axios'
import { Match, RankingRow, Tournament } from '@/types'
import { matchService, rankingService, tournamentService } from '@/lib/services'
import { subscribeToTournament } from '@/lib/events'
import { getErrorMessage } from '@/lib/errors'
import { LiveMatch, withClockOffset } from '@/lib/timer'

const byRoundAndPosition = (a: Match, b: Match) =>
  a.round - b.round || a.position - b.position

// Torneio, partidas e ranking de um torneio, mantidos em tempo real por SSE.
// Substitui o polling: a carga inicial usa REST e cada evento atualiza o estado.
export function useTournamentLive(id: string | undefined) {
  const [tournament, setTournament] = useState<Tournament | null>(null)
  const [matches, setMatches] = useState<LiveMatch[] | null>(null)
  const [ranking, setRanking] = useState<RankingRow[] | null>(null)
  const [error, setError] = useState('')
  const [unavailable, setUnavailable] = useState(false)
  const [connected, setConnected] = useState(false)
  // Incrementa quando a chave ou os times mudam, para as telas recarregarem a lista de times
  const [bracketVersion, setBracketVersion] = useState(0)
  const rankingTimer = useRef<number | undefined>(undefined)

  const reloadMatches = useCallback(async () => {
    if (!id) return
    const { data } = await matchService.getByTournament(id)
    setMatches(data.map(withClockOffset))
  }, [id])

  const reloadRanking = useCallback(async () => {
    if (!id) return
    const { data } = await rankingService.getByTournament(id)
    setRanking(data)
  }, [id])

  const reloadTournament = useCallback(async () => {
    if (!id) return
    const { data } = await tournamentService.getById(id)
    setTournament(data)
  }, [id])

  // Eventos de uma mesma ação chegam em sequência: junta as buscas do ranking
  const scheduleRankingReload = useCallback(() => {
    window.clearTimeout(rankingTimer.current)
    rankingTimer.current = window.setTimeout(() => {
      reloadRanking().catch(() => undefined)
    }, 150)
  }, [reloadRanking])

  const reloadAll = useCallback(async () => {
    await Promise.all([reloadTournament(), reloadMatches(), reloadRanking()])
  }, [reloadTournament, reloadMatches, reloadRanking])

  // Carga inicial
  useEffect(() => {
    if (!id) return
    let active = true
    setError('')
    setUnavailable(false)
    reloadAll().catch((err) => {
      if (!active) return
      setError(getErrorMessage(err, 'Não foi possível carregar o torneio.'))
      if (axios.isAxiosError(err) && err.response?.status === 404) setUnavailable(true)
    })
    return () => {
      active = false
    }
  }, [id, reloadAll])

  // Tempo real
  useEffect(() => {
    if (!id) return
    const unsubscribe = subscribeToTournament(id, {
      onOpen: () => {
        setConnected(true)
        // Eventos perdidos durante uma queda não são reenviados
        reloadMatches().catch(() => undefined)
        reloadRanking().catch(() => undefined)
      },
      onDisconnect: () => setConnected(false),
      onMatchUpdated: (match) => {
        setMatches((current) => {
          const next = withClockOffset(match)
          const rest = (current ?? []).filter((m) => m.id !== match.id)
          return [...rest, next].sort(byRoundAndPosition)
        })
        scheduleRankingReload()
      },
      onBracketChanged: () => {
        setBracketVersion((v) => v + 1)
        reloadMatches().catch(() => undefined)
        scheduleRankingReload()
      },
      onTournamentUpdated: (updated) => setTournament(updated),
      onUnavailable: () => {
        setConnected(false)
        setUnavailable(true)
        setError('Este torneio não está mais disponível.')
      },
    })
    return () => {
      unsubscribe()
      window.clearTimeout(rankingTimer.current)
      setConnected(false)
    }
  }, [id, reloadMatches, reloadRanking, scheduleRankingReload])

  return {
    tournament,
    matches,
    ranking,
    error,
    unavailable,
    connected,
    bracketVersion,
    // Recarrega tudo (útil após ações do dono; os eventos já cobrem o caso comum)
    refresh: reloadAll,
    reloadMatches,
    reloadRanking,
    // Atualiza uma partida com a resposta de uma ação, sem esperar o evento
    applyMatch: (match: Match) =>
      setMatches((current) =>
        [...(current ?? []).filter((m) => m.id !== match.id), withClockOffset(match)].sort(
          byRoundAndPosition,
        ),
      ),
  }
}
