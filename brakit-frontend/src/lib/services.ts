import api from '@/lib/api'
import {
  PageResponse,
  Tournament,
  Team,
  TeamWithMembers,
  TeamMember,
  User,
  CoOwner,
  LoginRequest,
  RegisterRequest,
  TokenResponse,
  CreateTournamentRequest,
  UpdateTournamentRequest,
  CreateTeamRequest,
  UpdateTeamRequest,
  MemberRequest,
  Match,
  RankingRow,
  ScoreRequest,
  ResultRequest,
} from '@/types'

type Id = string | number

// ============= Autenticação =============

export const authService = {
  login(data: LoginRequest) {
    return api.post<TokenResponse>('/auth/login', data)
  },
  register(data: RegisterRequest) {
    return api.post<User>('/auth/register', data)
  },
  me() {
    return api.get<User>('/auth/me')
  },
}

// ============= Torneios =============

export const tournamentService = {
  getAll(page = 0, size = 20) {
    return api.get<PageResponse<Tournament>>('/tournaments', {
      params: { page, size },
    })
  },
  getById(id: Id) {
    return api.get<Tournament>(`/tournaments/${id}`)
  },
  create(data: CreateTournamentRequest) {
    return api.post<Tournament>('/tournaments', data)
  },
  update(id: Id, data: UpdateTournamentRequest) {
    return api.put<Tournament>(`/tournaments/${id}`, data)
  },
  // Só o criador
  delete(id: Id) {
    return api.delete(`/tournaments/${id}`)
  },
}

// ============= Co-donos =============

export const coOwnerService = {
  // Qualquer dono (criador ou co-dono)
  list(tournamentId: Id) {
    return api.get<CoOwner[]>(`/tournaments/${tournamentId}/co-owners`)
  },
  // Só o criador
  add(tournamentId: Id, email: string) {
    return api.post<CoOwner>(`/tournaments/${tournamentId}/co-owners`, { email })
  },
  // Só o criador
  remove(tournamentId: Id, userId: Id) {
    return api.delete(`/tournaments/${tournamentId}/co-owners/${userId}`)
  },
}

// ============= Times =============

export const teamService = {
  getByTournament(tournamentId: Id) {
    return api.get<Team[]>(`/tournaments/${tournamentId}/teams`)
  },
  getById(tournamentId: Id, teamId: Id) {
    return api.get<Team>(`/tournaments/${tournamentId}/teams/${teamId}`)
  },
  create(tournamentId: Id, data: CreateTeamRequest) {
    return api.post<TeamWithMembers>(`/tournaments/${tournamentId}/teams`, data)
  },
  update(tournamentId: Id, teamId: Id, data: UpdateTeamRequest) {
    return api.put<Team>(`/tournaments/${tournamentId}/teams/${teamId}`, data)
  },
  delete(tournamentId: Id, teamId: Id) {
    return api.delete(`/tournaments/${tournamentId}/teams/${teamId}`)
  },
}

// ============= Integrantes de Time =============

export const teamMemberService = {
  getByTeam(tournamentId: Id, teamId: Id) {
    return api.get<TeamMember[]>(
      `/tournaments/${tournamentId}/teams/${teamId}/members`,
    )
  },
  getById(tournamentId: Id, teamId: Id, memberId: Id) {
    return api.get<TeamMember>(
      `/tournaments/${tournamentId}/teams/${teamId}/members/${memberId}`,
    )
  },
  add(tournamentId: Id, teamId: Id, data: MemberRequest) {
    return api.post<TeamMember>(
      `/tournaments/${tournamentId}/teams/${teamId}/members`,
      data,
    )
  },
  update(tournamentId: Id, teamId: Id, memberId: Id, data: MemberRequest) {
    return api.put<TeamMember>(
      `/tournaments/${tournamentId}/teams/${teamId}/members/${memberId}`,
      data,
    )
  },
  remove(tournamentId: Id, teamId: Id, memberId: Id) {
    return api.delete(
      `/tournaments/${tournamentId}/teams/${teamId}/members/${memberId}`,
    )
  },
}

// ============= Chaveamento =============

export const bracketService = {
  generate(tournamentId: Id) {
    return api.post<Match[]>(`/tournaments/${tournamentId}/bracket`)
  },
  reset(tournamentId: Id) {
    return api.delete(`/tournaments/${tournamentId}/bracket`)
  },
}

// ============= Partidas =============
// Ações que encerram uma partida também alteram a próxima partida (e, na final, o
// torneio): depois delas recarregue a lista ou aguarde os eventos SSE.

const matchPath = (tournamentId: Id, matchId: Id) =>
  `/tournaments/${tournamentId}/matches/${matchId}`

export const matchService = {
  getByTournament(tournamentId: Id) {
    return api.get<Match[]>(`/tournaments/${tournamentId}/matches`)
  },
  getById(tournamentId: Id, matchId: Id) {
    return api.get<Match>(matchPath(tournamentId, matchId))
  },
  start(tournamentId: Id, matchId: Id) {
    return api.post<Match>(`${matchPath(tournamentId, matchId)}/start`)
  },
  // Valor absoluto dos dois times
  setScore(tournamentId: Id, matchId: Id, data: ScoreRequest) {
    return api.patch<Match>(`${matchPath(tournamentId, matchId)}/score`, data)
  },
  // Soma delta (negativo subtrai) ao placar de um time
  incrementScore(tournamentId: Id, matchId: Id, teamId: number, delta: number) {
    return api.post<Match>(
      `${matchPath(tournamentId, matchId)}/score/increment`,
      { teamId, delta },
    )
  },
  // Encerra pelo placar. Empate: prorrogação (automático) ou 409 (manual)
  finish(tournamentId: Id, matchId: Id) {
    return api.post<Match>(`${matchPath(tournamentId, matchId)}/finish`)
  },
  // Vitória manual: prevalece sobre o placar
  declareWinner(tournamentId: Id, matchId: Id, teamId: number) {
    return api.post<Match>(`${matchPath(tournamentId, matchId)}/winner`, {
      teamId,
    })
  },
  // Desclassificação ou desistência: o adversário vence por W.O.
  disqualify(tournamentId: Id, matchId: Id, teamId: number) {
    return api.post<Match>(`${matchPath(tournamentId, matchId)}/disqualify`, {
      teamId,
    })
  },
  // Correção do resultado de uma partida encerrada
  correctResult(tournamentId: Id, matchId: Id, data: ResultRequest) {
    return api.put<Match>(`${matchPath(tournamentId, matchId)}/result`, data)
  },
  pauseTimer(tournamentId: Id, matchId: Id) {
    return api.post<Match>(`${matchPath(tournamentId, matchId)}/timer/pause`)
  },
  resumeTimer(tournamentId: Id, matchId: Id) {
    return api.post<Match>(`${matchPath(tournamentId, matchId)}/timer/resume`)
  },
}

// ============= Ranking =============

export const rankingService = {
  getByTournament(tournamentId: Id) {
    return api.get<RankingRow[]>(`/tournaments/${tournamentId}/ranking`)
  },
}
