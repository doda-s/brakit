import React from 'react'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { RulesForm, tiebreakLabel } from '@/lib/rules'
import { TiebreakMode } from '@/types'

interface Props {
  value: RulesForm
  onChange: (next: RulesForm) => void
  // Chave já gerada: pontos, placar de W.O. e desempate não podem mais mudar (RN05)
  locked?: boolean
}

const selectClass =
  'flex h-10 w-full rounded-md border border-input bg-background px-3 py-2 text-sm disabled:cursor-not-allowed disabled:opacity-60'

export const TournamentRulesFields: React.FC<Props> = ({ value, onChange, locked = false }) => {
  const set = (patch: Partial<RulesForm>) => onChange({ ...value, ...patch })

  return (
    <fieldset className="space-y-4 rounded-lg border border-gray-200 p-4">
      <legend className="px-2 text-sm font-semibold text-gray-700">Regras das partidas</legend>

      {locked && (
        <p className="text-xs text-gray-500">
          A chave já foi gerada: formato, pontos, placar de W.O. e desempate estão travados. Reinicie a
          chave para alterá-los. A duração só vale para partidas ainda não iniciadas.
        </p>
      )}

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
        <div className="space-y-2">
          <Label htmlFor="format">Formato</Label>
          <select id="format" className={selectClass} value="SINGLE_ELIMINATION" disabled onChange={() => undefined}>
            <option value="SINGLE_ELIMINATION">Mata-mata (eliminação simples)</option>
          </select>
        </div>

        <div className="space-y-2">
          <Label htmlFor="pointsPerWin">Pontos por vitória</Label>
          <Input
            id="pointsPerWin"
            type="number"
            min="1"
            step="1"
            value={value.pointsPerWin}
            disabled={locked}
            onChange={(e) => set({ pointsPerWin: e.target.value })}
            required
          />
        </div>

        <div className="space-y-2">
          <Label htmlFor="forfeitWinnerScore">W.O.: placar do vencedor</Label>
          <Input
            id="forfeitWinnerScore"
            type="number"
            min="0"
            step="1"
            value={value.forfeitWinnerScore}
            disabled={locked}
            onChange={(e) => set({ forfeitWinnerScore: e.target.value })}
            required
          />
        </div>

        <div className="space-y-2">
          <Label htmlFor="forfeitLoserScore">W.O.: placar do perdedor</Label>
          <Input
            id="forfeitLoserScore"
            type="number"
            min="0"
            step="1"
            value={value.forfeitLoserScore}
            disabled={locked}
            onChange={(e) => set({ forfeitLoserScore: e.target.value })}
            required
          />
        </div>

        <div className="space-y-2">
          <Label htmlFor="tiebreakMode">Desempate</Label>
          <select
            id="tiebreakMode"
            className={selectClass}
            value={value.tiebreakMode}
            disabled={locked}
            onChange={(e) => set({ tiebreakMode: e.target.value as TiebreakMode })}
          >
            {(Object.keys(tiebreakLabel) as TiebreakMode[]).map((mode) => (
              <option key={mode} value={mode}>
                {tiebreakLabel[mode]}
              </option>
            ))}
          </select>
        </div>

        <div className="space-y-2">
          <Label htmlFor="matchDurationMinutes">Duração da partida (minutos)</Label>
          <Input
            id="matchDurationMinutes"
            type="number"
            min="1"
            step="1"
            value={value.matchDurationMinutes}
            onChange={(e) => set({ matchDurationMinutes: e.target.value })}
            required
          />
        </div>
      </div>
    </fieldset>
  )
}
