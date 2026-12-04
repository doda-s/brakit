import React from 'react'
import { Trash2 } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { CoOwner } from '@/types'
import { coOwnerService } from '@/lib/services'
import { getErrorMessage } from '@/lib/errors'

interface Props {
  tournamentId: number
  // Só o criador adiciona e remove; os co-donos apenas veem a lista
  canManage: boolean
}

export const CoOwnersCard: React.FC<Props> = ({ tournamentId, canManage }) => {
  const [coOwners, setCoOwners] = React.useState<CoOwner[] | null>(null)
  const [email, setEmail] = React.useState('')
  const [isAdding, setIsAdding] = React.useState(false)
  const [error, setError] = React.useState('')

  React.useEffect(() => {
    let active = true
    coOwnerService
      .list(tournamentId)
      .then(({ data }) => active && setCoOwners(data))
      .catch((err) => active && setError(getErrorMessage(err, 'Não foi possível carregar os co-donos.')))
    return () => {
      active = false
    }
  }, [tournamentId])

  const handleAdd = async (event: React.FormEvent) => {
    event.preventDefault()
    setIsAdding(true)
    setError('')
    try {
      const { data } = await coOwnerService.add(tournamentId, email.trim())
      setCoOwners((current) => [...(current ?? []), data])
      setEmail('')
    } catch (err) {
      setError(getErrorMessage(err, 'Não foi possível adicionar o co-dono.'))
    } finally {
      setIsAdding(false)
    }
  }

  const handleRemove = async (coOwner: CoOwner) => {
    if (!window.confirm(`Remover "${coOwner.name}" dos co-donos?`)) return
    setError('')
    try {
      await coOwnerService.remove(tournamentId, coOwner.id)
      setCoOwners((current) => (current ?? []).filter((c) => c.id !== coOwner.id))
    } catch (err) {
      setError(getErrorMessage(err, 'Não foi possível remover o co-dono.'))
    }
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle>Co-donos</CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        <p className="text-sm text-gray-600">
          Co-donos têm as mesmas permissões do criador, exceto excluir o torneio e gerenciar co-donos.
        </p>

        {error && (
          <div role="alert" className="rounded-md bg-red-50 px-4 py-3 text-sm text-red-700">
            {error}
          </div>
        )}

        {coOwners === null && !error ? (
          <p className="text-sm text-gray-500">Carregando...</p>
        ) : coOwners && coOwners.length === 0 ? (
          <p className="text-sm text-gray-500">Nenhum co-dono cadastrado.</p>
        ) : (
          <ul className="space-y-2">
            {(coOwners ?? []).map((coOwner) => (
              <li
                key={coOwner.id}
                className="flex items-center justify-between gap-2 rounded-lg bg-gray-50 p-3"
              >
                <div>
                  <p className="font-medium">{coOwner.name}</p>
                  <p className="text-sm text-gray-600">{coOwner.email}</p>
                </div>
                {canManage && (
                  <Button
                    variant="ghost"
                    size="icon"
                    className="text-red-600"
                    title="Remover co-dono"
                    onClick={() => handleRemove(coOwner)}
                  >
                    <Trash2 className="h-4 w-4" />
                  </Button>
                )}
              </li>
            ))}
          </ul>
        )}

        {canManage && (
          <form onSubmit={handleAdd} className="space-y-2 border-t pt-4">
            <Label htmlFor="coOwnerEmail">Adicionar co-dono pelo e-mail</Label>
            <div className="flex gap-2">
              <Input
                id="coOwnerEmail"
                type="email"
                placeholder="usuario@exemplo.com"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                required
              />
              <Button type="submit" disabled={isAdding}>
                {isAdding ? 'Adicionando...' : 'Adicionar'}
              </Button>
            </div>
            <p className="text-xs text-gray-500">O usuário precisa ter uma conta cadastrada.</p>
          </form>
        )}
      </CardContent>
    </Card>
  )
}
