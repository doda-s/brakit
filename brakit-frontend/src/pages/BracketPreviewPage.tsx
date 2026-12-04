import React from 'react'
import { useParams } from 'react-router-dom'
import { getChampion } from '@/lib/bracket'
import { useTournamentLive } from '@/hooks/useTournamentLive'
import { BracketView } from '@/components/custom/BracketView'
import { TvLayout } from '@/components/custom/TvLayout'

export const BracketPreviewPage: React.FC = () => {
  const { id } = useParams<{ id: string }>()
  const { tournament, matches, error, connected } = useTournamentLive(id)
  const champion = matches ? getChampion(matches) : null

  return (
    <TvLayout
      title="Chave do torneio"
      subtitle={tournament?.name}
      error={tournament ? undefined : error}
      connected={connected}
    >
      {champion && <p className="mb-6 text-3xl font-bold text-yellow-300">Campeão: {champion.name}</p>}
      {!matches ? (
        <p className="text-2xl text-gray-300">Carregando...</p>
      ) : matches.length === 0 ? (
        <p className="text-2xl text-gray-300">O chaveamento ainda não foi gerado.</p>
      ) : (
        <BracketView matches={matches} tv />
      )}
    </TvLayout>
  )
}
