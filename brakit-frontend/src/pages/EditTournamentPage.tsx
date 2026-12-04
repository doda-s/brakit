import React from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { ArrowLeft } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Textarea } from '@/components/ui/textarea'
import { matchService, tournamentService } from '@/lib/services'
import { getErrorMessage } from '@/lib/errors'
import { RulesForm, formToRules, rulesToForm, validateRules } from '@/lib/rules'
import { TournamentRulesFields } from '@/components/custom/TournamentRulesFields'
import { Tournament, TournamentVisibility, UpdateTournamentRequest } from '@/types'

export const EditTournamentPage: React.FC = () => {
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const [original, setOriginal] = React.useState<Tournament | null>(null)
  const [hasBracket, setHasBracket] = React.useState(false)
  const [isLoading, setIsLoading] = React.useState(true)
  const [isSaving, setIsSaving] = React.useState(false)
  const [error, setError] = React.useState('')
  const [form, setForm] = React.useState({
    name: '',
    description: '',
    visibility: 'PUBLIC' as TournamentVisibility,
    teamCountLimit: '8',
  })
  const [rules, setRules] = React.useState<RulesForm | null>(null)

  React.useEffect(() => {
    if (!id) {
      setError('Torneio inválido.')
      setIsLoading(false)
      return
    }

    let isMounted = true

    const load = async () => {
      setIsLoading(true)
      setError('')

      try {
        const [{ data }, { data: matches }] = await Promise.all([
          tournamentService.getById(id),
          matchService.getByTournament(id),
        ])
        if (!isMounted) return

        // Só os donos (criador e co-donos) editam
        if (!data.viewerRole) {
          navigate(`/tournaments/${id}`, { replace: true })
          return
        }

        setOriginal(data)
        setHasBracket(matches.length > 0)
        setForm({
          name: data.name,
          description: data.description,
          visibility: data.visibility,
          teamCountLimit: String(data.teamCountLimit),
        })
        setRules(rulesToForm(data))
      } catch (err) {
        if (isMounted) {
          setError(getErrorMessage(err, 'Não foi possível carregar o torneio para edição.'))
        }
      } finally {
        if (isMounted) setIsLoading(false)
      }
    }

    load()

    return () => {
      isMounted = false
    }
  }, [id, navigate])

  const handleSubmit = async (event: React.FormEvent) => {
    event.preventDefault()
    if (!id || !original || !rules) return

    setError('')
    const rulesError = validateRules(rules)
    if (rulesError) {
      setError(rulesError)
      return
    }
    setIsSaving(true)

    // Depois da chave, limite de times e regras de resultado são travados (409): só enviamos o que mudou
    const next = formToRules(rules)
    const payload: UpdateTournamentRequest = {
      name: form.name.trim(),
      description: form.description.trim(),
      visibility: form.visibility,
      matchDurationSeconds: next.matchDurationSeconds,
    }
    const limit = Number(form.teamCountLimit)
    if (limit !== original.teamCountLimit) payload.teamCountLimit = limit
    if (next.pointsPerWin !== original.pointsPerWin) payload.pointsPerWin = next.pointsPerWin
    if (next.forfeitWinnerScore !== original.forfeitWinnerScore) {
      payload.forfeitWinnerScore = next.forfeitWinnerScore
    }
    if (next.forfeitLoserScore !== original.forfeitLoserScore) {
      payload.forfeitLoserScore = next.forfeitLoserScore
    }
    if (next.tiebreakMode !== original.tiebreakMode) payload.tiebreakMode = next.tiebreakMode

    try {
      await tournamentService.update(id, payload)
      navigate(`/tournaments/${id}`)
    } catch (err) {
      setError(getErrorMessage(err, 'Não foi possível salvar as alterações.'))
    } finally {
      setIsSaving(false)
    }
  }

  if (isLoading || !rules) {
    return (
      <div className="min-h-screen bg-gray-50">
        <div className="flex flex-col items-center justify-center gap-4 py-20">
          <p>{error || 'Carregando edição...'}</p>
          {error && (
            <Button variant="outline" onClick={() => navigate(`/tournaments/${id}`)}>
              Voltar
            </Button>
          )}
        </div>
      </div>
    )
  }

  return (
    <div className="min-h-screen bg-gray-50">
      <header className="border-b border-gray-200 bg-white">
        <div className="mx-auto max-w-7xl px-4 py-4 sm:px-6 lg:px-8">
          <Button variant="ghost" onClick={() => navigate(`/tournaments/${id}`)} className="mb-4 gap-2">
            <ArrowLeft className="h-4 w-4" />
            Voltar
          </Button>
          <h1 className="text-3xl font-bold tracking-tight text-gray-900">Editar Torneio</h1>
        </div>
      </header>

      <main className="mx-auto max-w-2xl px-4 py-8 sm:px-6 lg:px-8">
        <Card>
          <CardHeader>
            <CardTitle>Atualizar dados do torneio</CardTitle>
          </CardHeader>
          <CardContent>
            <form onSubmit={handleSubmit} className="space-y-6">
              {error && (
                <div role="alert" className="rounded-md bg-red-50 px-4 py-3 text-sm text-red-700">
                  {error}
                </div>
              )}

              <div className="space-y-2">
                <Label htmlFor="name">Nome do torneio *</Label>
                <Input
                  id="name"
                  value={form.name}
                  onChange={(event) => setForm((current) => ({ ...current, name: event.target.value }))}
                  required
                />
              </div>

              <div className="space-y-2">
                <Label htmlFor="description">Descrição *</Label>
                <Textarea
                  id="description"
                  required
                  rows={4}
                  value={form.description}
                  onChange={(event) =>
                    setForm((current) => ({ ...current, description: event.target.value }))
                  }
                />
              </div>

              <div className="grid grid-cols-1 gap-6 sm:grid-cols-2">
                <div className="space-y-2">
                  <Label htmlFor="teamCountLimit">Máximo de times</Label>
                  <Input
                    id="teamCountLimit"
                    type="number"
                    min="2"
                    value={form.teamCountLimit}
                    disabled={hasBracket}
                    onChange={(event) =>
                      setForm((current) => ({ ...current, teamCountLimit: event.target.value }))
                    }
                    required
                  />
                </div>

                <div className="space-y-2">
                  <Label htmlFor="visibility">Visibilidade</Label>
                  <select
                    id="visibility"
                    value={form.visibility}
                    onChange={(event) =>
                      setForm((current) => ({
                        ...current,
                        visibility: event.target.value as TournamentVisibility,
                      }))
                    }
                    className="flex h-10 w-full rounded-md border border-input bg-background px-3 py-2 text-sm"
                  >
                    <option value="PUBLIC">Público</option>
                    <option value="PRIVATE">Privado</option>
                  </select>
                </div>
              </div>

              <TournamentRulesFields value={rules} onChange={setRules} locked={hasBracket} />

              <div className="flex gap-3 pt-2">
                <Button type="submit" className="flex-1" disabled={isSaving}>
                  {isSaving ? 'Salvando...' : 'Salvar alterações'}
                </Button>
                <Button type="button" variant="outline" onClick={() => navigate(`/tournaments/${id}`)}>
                  Cancelar
                </Button>
              </div>
            </form>
          </CardContent>
        </Card>
      </main>
    </div>
  )
}
