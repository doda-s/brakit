import React from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { ArrowLeft, ExternalLink } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { Badge } from '@/components/ui/badge'
import { Card, CardContent } from '@/components/ui/card'
import { getErrorMessage } from '@/lib/errors'
import { currentRound, getChampion, groupByRound, roundName } from '@/lib/bracket'
import { useTournamentLive } from '@/hooks/useTournamentLive'
import { MatchControlCard } from '@/components/custom/MatchControlCard'

// Painel dos donos (criador e co-donos): controle das partidas em tempo real
export const ArbiterPanelPage: React.FC = () => {
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const { tournament, matches, error, connected, reloadMatches, reloadRanking } = useTournamentLive(id)
  const [actionError, setActionError] = React.useState('')
  const [busyId, setBusyId] = React.useState<number | null>(null)

  // Só os donos controlam partidas
  React.useEffect(() => {
    if (tournament && !tournament.viewerRole) {
      navigate(`/tournaments/${id}`, { replace: true })
    }
  }, [tournament, id, navigate])

  // Executa uma ação, mostra o erro e recarrega (os eventos SSE também chegam, mas isto garante
  // que o dono veja o resultado mesmo se o stream estiver reconectando)
  const run = async (matchId: number, action: () => Promise<unknown>, fallback: string) => {
    setBusyId(matchId)
    setActionError('')
    try {
      await action()
    } catch (err) {
      setActionError(getErrorMessage(err, fallback))
    } finally {
      await Promise.all([reloadMatches(), reloadRanking()]).catch(() => undefined)
      setBusyId(null)
    }
  }

  if (!tournament || !matches) {
    return (
      <div className="flex min-h-screen flex-col items-center justify-center gap-4 bg-gray-50">
        <p>{error || 'Carregando...'}</p>
        {error && (
          <Button variant="outline" onClick={() => navigate('/dashboard')}>
            Voltar
          </Button>
        )}
      </div>
    )
  }

  const rounds = groupByRound(matches)
  const total = rounds.length
  const active = currentRound(matches)
  const champion = getChampion(matches)

  return (
    <div className="min-h-screen bg-gray-50">
      <header className="border-b border-gray-200 bg-white">
        <div className="mx-auto max-w-5xl px-4 py-4 sm:px-6 lg:px-8">
          <Button variant="ghost" onClick={() => navigate(`/tournaments/${id}`)} className="mb-4 gap-2">
            <ArrowLeft className="h-4 w-4" />
            Voltar
          </Button>
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h1 className="text-3xl font-bold tracking-tight text-gray-900">Painel de controle</h1>
              <p className="mt-1 text-gray-600">{tournament.name}</p>
              <p className="mt-1 text-xs text-gray-400">
                <span
                  className={`mr-1 inline-block h-2 w-2 rounded-full ${connected ? 'bg-green-500' : 'bg-gray-300'}`}
                  aria-hidden="true"
                />
                {connected ? 'Em tempo real' : 'Reconectando...'}
                {' - '}desempate {tournament.tiebreakMode === 'AUTOMATIC' ? 'automático' : 'manual'}
              </p>
            </div>
            <div className="flex gap-2">
              <Button
                variant="outline"
                size="sm"
                onClick={() => window.open(`/preview/round/${id}`, '_blank', 'noopener')}
              >
                <ExternalLink className="mr-1 h-4 w-4" />
                Telão: round atual
              </Button>
              <Button
                variant="outline"
                size="sm"
                onClick={() => window.open(`/preview/bracket/${id}`, '_blank', 'noopener')}
              >
                <ExternalLink className="mr-1 h-4 w-4" />
                Telão: chave
              </Button>
            </div>
          </div>
          {champion && (
            <p className="mt-3 rounded-md bg-yellow-50 px-3 py-2 text-sm font-semibold text-yellow-800">
              Torneio encerrado. Campeão: {champion.name}. Você ainda pode corrigir a final.
            </p>
          )}
        </div>
      </header>

      <main className="mx-auto max-w-5xl space-y-8 px-4 py-8 sm:px-6 lg:px-8">
        {(actionError || error) && (
          <div role="alert" className="rounded-md bg-red-50 px-4 py-3 text-sm text-red-700">
            {actionError || error}
          </div>
        )}

        {matches.length === 0 && (
          <Card>
            <CardContent className="pt-6 text-center text-gray-500">
              O chaveamento ainda não foi gerado.
            </CardContent>
          </Card>
        )}

        {rounds.map((roundMatches, index) => (
          <section key={index} className="space-y-3">
            <h2 className="flex items-center gap-2 text-xl font-bold">
              {roundName(index + 1, total)}
              {active === index + 1 && <Badge>Round atual</Badge>}
            </h2>

            <div className="grid gap-4 md:grid-cols-2">
              {roundMatches
                .filter((m) => m.resultType !== 'BYE')
                .map((match) => (
                  <MatchControlCard
                    key={match.id}
                    match={match}
                    matches={matches}
                    tournament={tournament}
                    busy={busyId === match.id}
                    run={run}
                  />
                ))}
            </div>
            {roundMatches.some((m) => m.resultType === 'BYE') && (
              <p className="text-xs text-gray-500">
                {roundMatches.filter((m) => m.resultType === 'BYE').length} time(s) avançaram direto (bye) nesta
                rodada.
              </p>
            )}
          </section>
        ))}
      </main>
    </div>
  )
}
