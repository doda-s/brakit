import React from 'react'
import { useParams } from 'react-router-dom'
import { useTournamentLive } from '@/hooks/useTournamentLive'
import { RankingTable } from '@/components/custom/RankingTable'
import { TvLayout } from '@/components/custom/TvLayout'

export const RankingPreviewPage: React.FC = () => {
  const { id } = useParams<{ id: string }>()
  const { tournament, ranking, error, connected } = useTournamentLive(id)

  return (
    <TvLayout
      title="Ranking dos times"
      subtitle={tournament?.name}
      error={tournament ? undefined : error}
      connected={connected}
    >
      {!ranking ? (
        <p className="text-2xl text-gray-300">Carregando...</p>
      ) : ranking.length === 0 ? (
        <p className="text-2xl text-gray-300">Nenhum time cadastrado.</p>
      ) : (
        <RankingTable rows={ranking} tv />
      )}
    </TvLayout>
  )
}
