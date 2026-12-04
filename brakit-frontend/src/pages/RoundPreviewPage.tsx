import React from 'react'
import { useParams } from 'react-router-dom'
import { currentRound, getChampion, groupByRound, roundName } from '@/lib/bracket'
import { LiveMatch } from '@/lib/timer'
import { useTournamentLive } from '@/hooks/useTournamentLive'
import { MatchClock } from '@/components/custom/MatchClock'
import { TvLayout } from '@/components/custom/TvLayout'
import { cn } from '@/lib/utils'

const Team: React.FC<{ name: string | null; score: number; show: boolean; win: boolean }> = ({
  name,
  score,
  show,
  win,
}) => (
  <div className={cn('flex items-center justify-between gap-6 text-4xl font-bold', win && 'text-green-300')}>
    <span className="truncate">{name ?? 'A definir'}</span>
    {show && <span className="text-5xl tabular-nums">{score}</span>}
  </div>
)

export const RoundPreviewPage: React.FC = () => {
  const { id } = useParams<{ id: string }>()
  const { tournament, matches, error, connected } = useTournamentLive(id)

  const body = () => {
    if (!matches) return <p className="text-2xl text-gray-300">Carregando...</p>
    if (matches.length === 0) {
      return <p className="text-2xl text-gray-300">O chaveamento ainda não foi gerado.</p>
    }

    const champion = getChampion(matches)
    if (champion) {
      return (
        <p className="text-center text-6xl font-extrabold text-yellow-300">Campeão: {champion.name}</p>
      )
    }

    const round = currentRound(matches)
    const rounds = groupByRound(matches)
    const total = rounds.length
    const current = round ? rounds[round - 1].filter((m) => m.resultType !== 'BYE') : []

    // Próximos: demais partidas ainda não encerradas, das rodadas seguintes
    const upcoming: LiveMatch[] = round
      ? rounds
          .slice(round)
          .flat()
          .filter((m) => m.status !== 'FINISHED')
      : []

    return (
      <div className="space-y-10">
        <section>
          <h2 className="mb-4 text-3xl font-bold text-yellow-300">
            {round ? roundName(round, total) : 'Aguardando próxima rodada'}
          </h2>
          <div className="grid gap-6 lg:grid-cols-2">
            {current.map((m) => (
              <div
                key={m.id}
                className={cn(
                  'space-y-3 rounded-xl border-2 bg-gray-800 p-6',
                  m.status === 'IN_PROGRESS' ? 'border-red-400' : 'border-gray-600',
                  m.status === 'FINISHED' && 'opacity-60',
                )}
              >
                <Team
                  name={m.team1Name}
                  score={m.team1Score}
                  show={m.status !== 'SCHEDULED'}
                  win={m.status === 'FINISHED' && m.winnerId === m.team1Id}
                />
                <p className="text-center text-xl text-gray-400">vs</p>
                <Team
                  name={m.team2Name}
                  score={m.team2Score}
                  show={m.status !== 'SCHEDULED'}
                  win={m.status === 'FINISHED' && m.winnerId === m.team2Id}
                />
                {m.status !== 'SCHEDULED' && (
                  <div className="flex flex-wrap items-center justify-center gap-4 pt-2">
                    <MatchClock match={m} tv />
                    {m.status === 'IN_PROGRESS' && (
                      <span
                        className={cn(
                          'text-xl font-semibold',
                          m.overtime ? 'animate-pulse text-red-300' : 'text-red-300',
                        )}
                      >
                        {m.overtime ? 'Morte súbita' : 'Em andamento'}
                      </span>
                    )}
                    {m.status === 'FINISHED' && m.overtime && (
                      <span className="text-xl text-gray-300">Decidida na prorrogação</span>
                    )}
                  </div>
                )}
              </div>
            ))}
          </div>
        </section>

        {upcoming.length > 0 && (
          <section>
            <h2 className="mb-4 text-3xl font-bold text-yellow-300">Próximas partidas</h2>
            <ul className="space-y-2 text-2xl">
              {upcoming.map((m) => (
                <li key={m.id} className="flex justify-between gap-4 border-b border-gray-700 py-2">
                  <span className="text-gray-400">{roundName(m.round, total)}</span>
                  <span>
                    {m.team1Name ?? 'A definir'} x {m.team2Name ?? 'A definir'}
                  </span>
                </li>
              ))}
            </ul>
          </section>
        )}
      </div>
    )
  }

  return (
    <TvLayout
      title="Round atual"
      subtitle={tournament?.name}
      error={tournament ? undefined : error}
      connected={connected}
    >
      {body()}
    </TvLayout>
  )
}
