import React from 'react'
import { LiveMatch, clockLabel, isTimeUp } from '@/lib/timer'
import { useNow } from '@/hooks/useNow'
import { cn } from '@/lib/utils'

interface Props {
  match: LiveMatch
  tv?: boolean
  className?: string
}

// Cronômetro progressivo da partida. O tempo vem sempre da fórmula do servidor
// (elapsed + agora - timerRunningSince), nunca de um contador local.
export const MatchClock: React.FC<Props> = ({ match, tv = false, className }) => {
  const running = match.status === 'IN_PROGRESS' && !!match.timerRunningSince
  const now = useNow(running)

  if (match.status === 'SCHEDULED') return null

  const timeUp = match.status === 'IN_PROGRESS' && isTimeUp(match, now)
  const paused = match.status === 'IN_PROGRESS' && !match.timerRunningSince

  return (
    <span
      className={cn(
        'inline-flex items-center gap-2 font-mono tabular-nums',
        tv ? 'text-3xl' : 'text-sm',
        className,
      )}
      aria-label="Cronômetro da partida"
    >
      <span className={cn(timeUp && (tv ? 'text-red-300' : 'text-red-600'))}>
        {clockLabel(match, now)}
      </span>
      {paused && (
        <span className={cn('font-sans', tv ? 'text-xl text-yellow-300' : 'text-xs text-yellow-700')}>
          Pausado
        </span>
      )}
      {timeUp && (
        <span className={cn('font-sans font-semibold', tv ? 'text-xl text-red-300' : 'text-xs text-red-600')}>
          Tempo esgotado
        </span>
      )}
    </span>
  )
}
