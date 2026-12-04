import React from 'react'
import { Minus, Pause, Play, Plus } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { Badge } from '@/components/ui/badge'
import { Input } from '@/components/ui/input'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Tournament } from '@/types'
import { matchService } from '@/lib/services'
import { canCorrect, isReady, matchStatusLabel, resultLabel } from '@/lib/bracket'
import { LiveMatch } from '@/lib/timer'
import { MatchClock } from '@/components/custom/MatchClock'
import { cn } from '@/lib/utils'

interface Props {
  match: LiveMatch
  matches: LiveMatch[]
  tournament: Tournament
  busy: boolean
  // Executa uma chamada da API, mostra o erro (se houver) e atualiza os dados
  run: (matchId: number, action: () => Promise<unknown>, fallback: string) => Promise<void>
}

export const MatchControlCard: React.FC<Props> = ({ match, matches, tournament, busy, run }) => {
  const tid = tournament.id
  const [showExact, setShowExact] = React.useState(false)
  const [exact, setExact] = React.useState({ team1: '0', team2: '0' })
  const [showCorrect, setShowCorrect] = React.useState(false)
  const [correction, setCorrection] = React.useState({ winnerId: '', team1: '0', team2: '0' })

  const finished = match.status === 'FINISHED'
  const inProgress = match.status === 'IN_PROGRESS'
  const ready = isReady(match)
  const tied = match.team1Score === match.team2Score
  const running = !!match.timerRunningSince

  const sides = [
    { n: 1 as const, teamId: match.team1Id, name: match.team1Name, score: match.team1Score },
    { n: 2 as const, teamId: match.team2Id, name: match.team2Name, score: match.team2Score },
  ]

  const openExact = () => {
    setExact({ team1: String(match.team1Score), team2: String(match.team2Score) })
    setShowExact(true)
  }

  const openCorrection = () => {
    setCorrection({
      winnerId: String(match.winnerId ?? ''),
      team1: String(match.team1Score),
      team2: String(match.team2Score),
    })
    setShowCorrect(true)
  }

  const confirmAndRun = (message: string, action: () => Promise<unknown>, fallback: string) => {
    if (!window.confirm(message)) return
    void run(match.id, action, fallback)
  }

  return (
    <Card className={cn(inProgress && 'ring-1 ring-red-300')}>
      <CardHeader className="pb-2">
        <CardTitle className="flex flex-wrap items-center justify-between gap-2 text-base">
          <span>Partida {match.position + 1}</span>
          <span className="flex items-center gap-2">
            <MatchClock match={match} />
            <Badge variant={inProgress ? 'destructive' : 'secondary'}>{matchStatusLabel(match)}</Badge>
          </span>
        </CardTitle>
      </CardHeader>

      <CardContent className="space-y-3">
        {sides.map((side) => (
          <div
            key={side.n}
            className={cn(
              'flex items-center justify-between gap-2 rounded-md p-2',
              finished && match.winnerId === side.teamId
                ? 'bg-green-50 font-semibold text-green-800'
                : 'bg-gray-50',
            )}
          >
            <span className="truncate">{side.name ?? 'A definir'}</span>
            <div className="flex items-center gap-1">
              {inProgress && side.teamId != null && (
                <Button
                  size="icon"
                  variant="outline"
                  className="h-8 w-8"
                  aria-label={`Diminuir placar de ${side.name}`}
                  disabled={busy || side.score === 0}
                  onClick={() =>
                    run(
                      match.id,
                      () => matchService.incrementScore(tid, match.id, side.teamId!, -1),
                      'Não foi possível atualizar o placar.',
                    )
                  }
                >
                  <Minus className="h-4 w-4" />
                </Button>
              )}
              <span className="w-8 text-center text-lg font-bold tabular-nums">
                {match.resultType === 'BYE' ? '-' : side.score}
              </span>
              {inProgress && side.teamId != null && (
                <Button
                  size="icon"
                  variant="outline"
                  className="h-8 w-8"
                  aria-label={`Aumentar placar de ${side.name}`}
                  disabled={busy}
                  onClick={() =>
                    run(
                      match.id,
                      () => matchService.incrementScore(tid, match.id, side.teamId!, 1),
                      'Não foi possível atualizar o placar.',
                    )
                  }
                >
                  <Plus className="h-4 w-4" />
                </Button>
              )}
            </div>
          </div>
        ))}

        {match.overtime && inProgress && (
          <p className="rounded-md bg-red-50 px-3 py-2 text-sm font-semibold text-red-700">
            Prorrogação (morte súbita): o primeiro ponto que desfizer o empate encerra a partida.
          </p>
        )}

        {finished && match.resultType && (
          <p className="text-xs text-gray-500">
            Resultado: {resultLabel[match.resultType]}
            {match.overtime ? ' (decidida na prorrogação)' : ''}
          </p>
        )}

        {/* Fluxo normal da partida */}
        {!finished && (
          <div className="flex flex-wrap gap-2">
            {match.status === 'SCHEDULED' && (
              <Button
                size="sm"
                disabled={busy || !ready}
                title={!ready ? 'Aguardando os times desta partida' : undefined}
                onClick={() =>
                  run(match.id, () => matchService.start(tid, match.id), 'Não foi possível iniciar a partida.')
                }
              >
                Iniciar partida
              </Button>
            )}

            {inProgress && (
              <>
                <Button
                  size="sm"
                  disabled={busy || (tied && tournament.tiebreakMode === 'MANUAL')}
                  title={
                    tied && tournament.tiebreakMode === 'MANUAL'
                      ? 'Empate no modo manual: ajuste o placar ou declare o vencedor'
                      : tied
                        ? 'Empate: a partida entra em prorrogação (morte súbita)'
                        : undefined
                  }
                  onClick={() =>
                    run(match.id, () => matchService.finish(tid, match.id), 'Não foi possível encerrar a partida.')
                  }
                >
                  {tied && tournament.tiebreakMode === 'AUTOMATIC' ? 'Encerrar (ir para prorrogação)' : 'Encerrar pelo placar'}
                </Button>
                <Button
                  size="sm"
                  variant="outline"
                  disabled={busy}
                  onClick={() =>
                    run(
                      match.id,
                      () => (running ? matchService.pauseTimer(tid, match.id) : matchService.resumeTimer(tid, match.id)),
                      'Não foi possível alterar o cronômetro.',
                    )
                  }
                >
                  {running ? <Pause className="mr-1 h-4 w-4" /> : <Play className="mr-1 h-4 w-4" />}
                  {running ? 'Pausar' : 'Retomar'} cronômetro
                </Button>
                <Button size="sm" variant="outline" disabled={busy} onClick={showExact ? () => setShowExact(false) : openExact}>
                  Definir placar
                </Button>
              </>
            )}
          </div>
        )}

        {/* Valor exato do placar */}
        {inProgress && showExact && (
          <form
            className="flex flex-wrap items-end gap-2 rounded-md border p-3"
            onSubmit={(e) => {
              e.preventDefault()
              void run(
                match.id,
                () =>
                  matchService.setScore(tid, match.id, {
                    team1Score: Number(exact.team1),
                    team2Score: Number(exact.team2),
                  }),
                'Não foi possível definir o placar.',
              ).then(() => setShowExact(false))
            }}
          >
            {sides.map((side) => (
              <label key={side.n} className="flex flex-col gap-1 text-xs text-gray-600">
                {side.name ?? 'Time'}
                <Input
                  type="number"
                  min="0"
                  step="1"
                  className="w-24"
                  value={side.n === 1 ? exact.team1 : exact.team2}
                  onChange={(e) =>
                    setExact((cur) => (side.n === 1 ? { ...cur, team1: e.target.value } : { ...cur, team2: e.target.value }))
                  }
                  required
                />
              </label>
            ))}
            <Button type="submit" size="sm" disabled={busy}>
              Aplicar
            </Button>
          </form>
        )}

        {/* Decisões dos donos: partida agendada (com os dois times) ou em andamento */}
        {!finished && ready && (
          <div className="space-y-2 border-t pt-3">
            <p className="text-xs font-semibold uppercase text-gray-500">Decisões dos donos</p>
            <div className="flex flex-wrap gap-2">
              {sides.map((side) => (
                <Button
                  key={`w${side.n}`}
                  size="sm"
                  variant="outline"
                  disabled={busy}
                  onClick={() =>
                    confirmAndRun(
                      `Declarar "${side.name}" vencedor, independentemente do placar?`,
                      () => matchService.declareWinner(tid, match.id, side.teamId!),
                      'Não foi possível declarar o vencedor.',
                    )
                  }
                >
                  Vitória: {side.name}
                </Button>
              ))}
            </div>
            <div className="flex flex-wrap gap-2">
              {sides.map((side) => (
                <Button
                  key={`d${side.n}`}
                  size="sm"
                  variant="outline"
                  className="text-red-600"
                  disabled={busy}
                  onClick={() =>
                    confirmAndRun(
                      `Desclassificar (ou registrar desistência de) "${side.name}"? O adversário vence por W.O. (${tournament.forfeitWinnerScore}x${tournament.forfeitLoserScore} se não estiver à frente) e o time é eliminado.`,
                      () => matchService.disqualify(tid, match.id, side.teamId!),
                      'Não foi possível desclassificar o time.',
                    )
                  }
                >
                  Desclassificar {side.name}
                </Button>
              ))}
            </div>
          </div>
        )}

        {/* Correção do resultado de uma partida encerrada (RN08) */}
        {finished && canCorrect(match, matches) && (
          <div className="space-y-2 border-t pt-3">
            {!showCorrect ? (
              <Button size="sm" variant="outline" disabled={busy} onClick={openCorrection}>
                Corrigir resultado
              </Button>
            ) : (
              <form
                className="space-y-3 rounded-md border p-3"
                onSubmit={(e) => {
                  e.preventDefault()
                  void run(
                    match.id,
                    () =>
                      matchService.correctResult(tid, match.id, {
                        winnerId: Number(correction.winnerId),
                        team1Score: Number(correction.team1),
                        team2Score: Number(correction.team2),
                      }),
                    'Não foi possível corrigir o resultado.',
                  ).then(() => setShowCorrect(false))
                }}
              >
                <p className="text-xs text-gray-500">
                  O vencedor precisa ter mais pontos que o adversário. O resultado corrigido fica como decisão dos
                  donos e só é possível enquanto a próxima partida não começou.
                </p>
                <label className="flex flex-col gap-1 text-xs text-gray-600">
                  Vencedor
                  <select
                    className="h-10 rounded-md border border-input bg-background px-3 text-sm"
                    value={correction.winnerId}
                    onChange={(e) => setCorrection((cur) => ({ ...cur, winnerId: e.target.value }))}
                    required
                  >
                    <option value="" disabled>
                      Selecione
                    </option>
                    {sides.map((side) => (
                      <option key={side.n} value={side.teamId ?? ''}>
                        {side.name}
                      </option>
                    ))}
                  </select>
                </label>
                <div className="flex flex-wrap gap-2">
                  {sides.map((side) => (
                    <label key={side.n} className="flex flex-col gap-1 text-xs text-gray-600">
                      Placar: {side.name}
                      <Input
                        type="number"
                        min="0"
                        step="1"
                        className="w-28"
                        value={side.n === 1 ? correction.team1 : correction.team2}
                        onChange={(e) =>
                          setCorrection((cur) =>
                            side.n === 1 ? { ...cur, team1: e.target.value } : { ...cur, team2: e.target.value },
                          )
                        }
                        required
                      />
                    </label>
                  ))}
                </div>
                <div className="flex gap-2">
                  <Button type="submit" size="sm" disabled={busy}>
                    Salvar correção
                  </Button>
                  <Button type="button" size="sm" variant="outline" onClick={() => setShowCorrect(false)}>
                    Cancelar
                  </Button>
                </div>
              </form>
            )}
          </div>
        )}
      </CardContent>
    </Card>
  )
}
