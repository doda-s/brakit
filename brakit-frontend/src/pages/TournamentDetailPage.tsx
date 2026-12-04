import React from 'react'
import { useParams, useNavigate } from 'react-router-dom'
import { Button } from '@/components/ui/button'
import { Badge } from '@/components/ui/badge'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { ArrowLeft, ExternalLink, Plus, Trash2, Trophy } from 'lucide-react'
import { Team } from '@/types'
import { bracketService, teamService, tournamentService } from '@/lib/services'
import { getErrorMessage } from '@/lib/errors'
import { getChampion } from '@/lib/bracket'
import { useTournamentLive } from '@/hooks/useTournamentLive'
import { BracketView } from '@/components/custom/BracketView'
import { RankingTable } from '@/components/custom/RankingTable'
import { CoOwnersCard } from '@/components/custom/CoOwnersCard'
import { tiebreakLabel, tournamentStatusLabel as statusText } from '@/lib/rules'

export const TournamentDetailPage: React.FC = () => {
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const live = useTournamentLive(id)
  const { tournament, matches, ranking, error, unavailable, connected, bracketVersion, refresh } = live
  const [teams, setTeams] = React.useState<Team[]>([])
  const [actionError, setActionError] = React.useState('')
  const [isGenerating, setIsGenerating] = React.useState(false)

  // Times: carga inicial e sempre que a chave ou os times mudam (evento bracket-changed)
  React.useEffect(() => {
    if (!id || unavailable) return
    let active = true
    teamService
      .getByTournament(id)
      .then(({ data }) => active && setTeams(data))
      .catch(() => undefined)
    return () => {
      active = false
    }
  }, [id, unavailable, bracketVersion])

  const isOwner = !!tournament?.viewerRole
  const isCreator = tournament?.viewerRole === 'CREATOR'
  const hasBracket = (matches?.length ?? 0) > 0
  const champion = matches ? getChampion(matches) : null

  const handleDeleteTeam = async (team: Team) => {
    if (!id || !window.confirm(`Excluir o time "${team.name}"?`)) return
    setActionError('')
    try {
      await teamService.delete(id, team.id)
      setTeams((current) => current.filter((t) => t.id !== team.id))
    } catch (err) {
      setActionError(getErrorMessage(err, 'Não foi possível excluir o time.'))
    }
  }

  const handleDeleteTournament = async () => {
    if (
      !id ||
      !tournament ||
      !window.confirm(
        `Excluir o torneio "${tournament.name}"? Todos os times, integrantes e partidas serão removidos.`,
      )
    ) {
      return
    }
    setActionError('')
    try {
      await tournamentService.delete(id)
      navigate('/dashboard')
    } catch (err) {
      setActionError(getErrorMessage(err, 'Não foi possível excluir o torneio.'))
    }
  }

  const handleGenerate = async () => {
    if (!id) return
    if (
      !window.confirm('Gerar o chaveamento? Depois disso não será possível adicionar ou excluir times.')
    ) {
      return
    }
    setIsGenerating(true)
    setActionError('')
    try {
      await bracketService.generate(id)
      await refresh()
    } catch (err) {
      setActionError(getErrorMessage(err, 'Não foi possível gerar o chaveamento.'))
    } finally {
      setIsGenerating(false)
    }
  }

  const handleReset = async () => {
    if (
      !id ||
      !window.confirm(
        'Reiniciar o chaveamento? Todas as partidas, resultados e desclassificações serão apagados.',
      )
    ) {
      return
    }
    setActionError('')
    try {
      await bracketService.reset(id)
      await refresh()
    } catch (err) {
      setActionError(getErrorMessage(err, 'Não foi possível reiniciar o chaveamento.'))
    }
  }

  if (!tournament) {
    return (
      <div className="min-h-screen bg-gray-50">
        <div className="flex flex-col items-center justify-center gap-4 py-20">
          <p>{error || 'Carregando...'}</p>
          {error && (
            <Button variant="outline" onClick={() => navigate('/dashboard')}>
              Voltar
            </Button>
          )}
        </div>
      </div>
    )
  }

  const isFull = teams.length >= tournament.teamCountLimit
  const canAddTeams = isOwner && !hasBracket && !isFull
  const openPreview = (path: string) => window.open(path, '_blank', 'noopener')

  return (
    <div className="min-h-screen bg-gray-50">
      <header className="border-b border-gray-200 bg-white">
        <div className="mx-auto max-w-7xl px-4 py-4 sm:px-6 lg:px-8">
          <Button variant="ghost" onClick={() => navigate('/dashboard')} className="mb-4 gap-2">
            <ArrowLeft className="h-4 w-4" />
            Voltar
          </Button>
          <div className="flex flex-wrap items-center gap-3">
            <h1 className="text-3xl font-bold tracking-tight text-gray-900">{tournament.name}</h1>
            <Badge variant={tournament.status === 'IN_PROGRESS' ? 'destructive' : 'secondary'}>
              {statusText[tournament.status]}
            </Badge>
            {tournament.viewerRole && (
              <Badge variant="outline">
                {tournament.viewerRole === 'CREATOR' ? 'Criador' : 'Co-dono'}
              </Badge>
            )}
          </div>
          <p className="mt-1 text-gray-600">{tournament.description}</p>
          <p className="mt-2 text-xs uppercase tracking-wide text-gray-400">
            {tournament.visibility === 'PUBLIC' ? 'Público' : 'Privado'} - {teams.length}/
            {tournament.teamCountLimit} times - mata-mata - {tournament.pointsPerWin} pt por vitória - W.O.{' '}
            {tournament.forfeitWinnerScore}x{tournament.forfeitLoserScore} - desempate{' '}
            {tournament.tiebreakMode === 'AUTOMATIC' ? 'automático' : 'manual'} -{' '}
            {Math.round(tournament.matchDurationSeconds / 60)} min por partida
          </p>
          <p className="mt-1 text-xs text-gray-400" title={tiebreakLabel[tournament.tiebreakMode]}>
            <span
              className={`mr-1 inline-block h-2 w-2 rounded-full ${connected ? 'bg-green-500' : 'bg-gray-300'}`}
              aria-hidden="true"
            />
            {connected ? 'Atualização em tempo real ativa' : 'Reconectando às atualizações em tempo real...'}
          </p>
          {error && <p className="mt-2 text-sm text-red-600">{error}</p>}
          {champion && (
            <p className="mt-3 inline-flex items-center gap-2 rounded-md bg-yellow-50 px-3 py-2 text-sm font-semibold text-yellow-800">
              <Trophy className="h-4 w-4" />
              Campeão: {champion.name}
            </p>
          )}
          {isOwner && (
            <div className="mt-4 flex flex-wrap gap-2">
              <Button variant="outline" onClick={() => navigate(`/tournaments/${id}/edit`)}>
                Editar torneio
              </Button>
              {isCreator && (
                <Button variant="outline" className="text-red-600" onClick={handleDeleteTournament}>
                  Excluir torneio
                </Button>
              )}
            </div>
          )}
        </div>
      </header>

      <main className="mx-auto max-w-7xl space-y-4 px-4 py-8 sm:px-6 lg:px-8">
        {actionError && (
          <div role="alert" className="rounded-md bg-red-50 px-4 py-3 text-sm text-red-700">
            {actionError}
          </div>
        )}

        <Tabs defaultValue="teams" className="w-full">
          <TabsList>
            <TabsTrigger value="teams">Times</TabsTrigger>
            <TabsTrigger value="bracket">Chaveamento</TabsTrigger>
            <TabsTrigger value="ranking">Ranking</TabsTrigger>
            {isOwner && <TabsTrigger value="coowners">Co-donos</TabsTrigger>}
          </TabsList>

          {/* Times */}
          <TabsContent value="teams" className="space-y-4">
            <div className="flex items-center justify-between">
              <h2 className="text-xl font-bold">Times</h2>
              {isOwner && (
                <Button
                  disabled={!canAddTeams}
                  title={
                    hasBracket
                      ? 'Chaveamento gerado: não é possível adicionar times'
                      : isFull
                        ? 'Limite de times atingido'
                        : undefined
                  }
                  onClick={() => navigate(`/tournaments/${id}/teams/create`)}
                >
                  <Plus className="mr-2 h-4 w-4" />
                  Novo Time
                </Button>
              )}
            </div>

            {hasBracket && isOwner && (
              <p className="text-sm text-gray-500">
                O chaveamento já foi gerado. Times não podem ser adicionados nem excluídos (você ainda pode
                renomeá-los e editar integrantes, exceto enquanto o time estiver em uma partida em andamento).
              </p>
            )}

            {!hasBracket && isFull && isOwner && (
              <p className="text-sm text-gray-500">
                Limite de {tournament.teamCountLimit} times atingido. Para adicionar mais times, aumente o
                máximo em{' '}
                <Button
                  variant="link"
                  className="h-auto p-0 align-baseline text-blue-600"
                  onClick={() => navigate(`/tournaments/${id}/edit`)}
                >
                  Editar torneio
                </Button>
                .
              </p>
            )}

            {teams.length === 0 ? (
              <Card>
                <CardContent className="pt-6 text-center">
                  <p className="text-gray-500">Nenhum time cadastrado</p>
                </CardContent>
              </Card>
            ) : (
              <div className="grid grid-cols-1 gap-4 md:grid-cols-2 lg:grid-cols-3">
                {teams.map((team) => (
                  <Card key={team.id}>
                    <CardHeader>
                      <CardTitle className="flex items-center justify-between">
                        <span>{team.name}</span>
                        {isOwner && !hasBracket && (
                          <Button
                            variant="ghost"
                            size="icon"
                            className="text-red-600"
                            title="Excluir time"
                            onClick={() => handleDeleteTeam(team)}
                          >
                            <Trash2 className="h-4 w-4" />
                          </Button>
                        )}
                      </CardTitle>
                    </CardHeader>
                    <CardContent>
                      <Button
                        variant="outline"
                        className="w-full"
                        onClick={() => navigate(`/tournaments/${id}/teams/${team.id}`)}
                      >
                        {isOwner ? 'Gerenciar' : 'Ver integrantes'}
                      </Button>
                    </CardContent>
                  </Card>
                ))}
              </div>
            )}
          </TabsContent>

          {/* Chaveamento */}
          <TabsContent value="bracket" className="space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="text-xl font-bold">Chaveamento</h2>
              <div className="flex flex-wrap gap-2">
                {hasBracket && (
                  <>
                    <Button variant="outline" size="sm" onClick={() => openPreview(`/preview/bracket/${id}`)}>
                      <ExternalLink className="mr-1 h-4 w-4" />
                      Telão: chave
                    </Button>
                    <Button variant="outline" size="sm" onClick={() => openPreview(`/preview/round/${id}`)}>
                      <ExternalLink className="mr-1 h-4 w-4" />
                      Telão: round atual
                    </Button>
                  </>
                )}
                {isOwner && hasBracket && (
                  <>
                    <Button size="sm" onClick={() => navigate(`/tournaments/${id}/arbiter`)}>
                      Painel de controle
                    </Button>
                    <Button variant="outline" size="sm" className="text-red-600" onClick={handleReset}>
                      Reiniciar chave
                    </Button>
                  </>
                )}
                {isOwner && !hasBracket && (
                  <Button
                    onClick={handleGenerate}
                    disabled={isGenerating || teams.length < 2}
                    title={teams.length < 2 ? 'Cadastre ao menos 2 times' : undefined}
                  >
                    {isGenerating ? 'Gerando...' : 'Gerar Chaveamento'}
                  </Button>
                )}
              </div>
            </div>

            {hasBracket && matches ? (
              <Card>
                <CardContent className="pt-6">
                  <BracketView matches={matches} />
                </CardContent>
              </Card>
            ) : (
              <Card>
                <CardContent className="pt-6 text-center">
                  <p className="text-gray-500">
                    {isOwner
                      ? 'Cadastre ao menos 2 times e gere o chaveamento (mata-mata).'
                      : 'O chaveamento ainda não foi gerado.'}
                  </p>
                </CardContent>
              </Card>
            )}
          </TabsContent>

          {/* Ranking */}
          <TabsContent value="ranking" className="space-y-4">
            <div className="flex items-center justify-between">
              <h2 className="text-xl font-bold">Ranking</h2>
              <Button variant="outline" size="sm" onClick={() => openPreview(`/preview/ranking/${id}`)}>
                <ExternalLink className="mr-1 h-4 w-4" />
                Telão: ranking
              </Button>
            </div>

            {!ranking || ranking.length === 0 ? (
              <Card>
                <CardContent className="pt-6 text-center">
                  <p className="text-gray-500">Sem dados ainda</p>
                </CardContent>
              </Card>
            ) : (
              <Card>
                <CardContent className="overflow-x-auto pt-6">
                  <RankingTable rows={ranking} />
                  <p className="mt-4 text-xs text-gray-500">
                    Vitória (por placar, decisão dos donos ou W.O.) vale {tournament.pointsPerWin} pontos.
                    Desempate: saldo de placar, depois pontos marcados e nome. O campeão aparece sempre em
                    primeiro. J = jogos, V = vitórias, D = derrotas.
                  </p>
                </CardContent>
              </Card>
            )}
          </TabsContent>

          {/* Co-donos */}
          {isOwner && (
            <TabsContent value="coowners">
              <CoOwnersCard tournamentId={tournament.id} canManage={isCreator} />
            </TabsContent>
          )}
        </Tabs>
      </main>
    </div>
  )
}
