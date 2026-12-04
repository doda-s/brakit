// Mock API server for the BrakIt frontend.
// Pure Node.js (no dependencies): roda sem Java, Maven, Docker ou Postgres.
// Reproduz o contrato do backend (brakit-api) e as regras de docs/requirements.md:
// co-donos, configuracoes do torneio, chave, partidas, desempate, correcao de
// resultado, cronometro, ranking e eventos SSE por torneio.

import { createServer } from 'node:http'

const PORT = Number(process.env.MOCK_PORT || 8080)
const KEEP_ALIVE_MS = 15000

// ----- Armazenamento em memoria (ids por "tabela", como no banco) -----
const counters = {}
const nextId = (table) => (counters[table] = (counters[table] ?? 0) + 1)

const users = []
const tournaments = []
const teams = [] // { id, tournamentId, name }
const members = [] // { id, teamId, name, role }
const matches = [] // ver newMatch()

function addUser(name, email, password) {
  const u = { id: nextId('user'), name, email, password }
  users.push(u)
  return u
}

const demo = addUser('Demo User', 'demo@brakit.com', '12345678')
addUser('Outro Usuario', 'outro@brakit.com', '12345678')

const DEFAULTS = {
  format: 'SINGLE_ELIMINATION',
  pointsPerWin: 3,
  forfeitWinnerScore: 3,
  forfeitLoserScore: 0,
  tiebreakMode: 'AUTOMATIC',
  matchDurationSeconds: 300,
}

function addTournament(ownerId, fields) {
  const t = {
    id: nextId('tournament'),
    ownerId,
    coOwnerIds: [],
    status: 'SCHEDULED',
    ...DEFAULTS,
    ...fields,
  }
  tournaments.push(t)
  return t
}

const seeded = addTournament(demo.id, {
  name: 'Campeonato de Exemplo',
  description: 'Torneio de demonstração criado pelo mock',
  visibility: 'PUBLIC',
  teamCountLimit: 8,
})
for (const name of ['Alfa', 'Beta', 'Gama', 'Delta']) {
  teams.push({ id: nextId('team'), tournamentId: seeded.id, name })
}

// ----- Erros no formato ErrorResponse { status, message } -----
class ApiError extends Error {
  constructor(status, message) {
    super(message)
    this.status = status
  }
}
const notFound = (m) => new ApiError(404, m)
const conflict = (m) => new ApiError(409, m)
const badRequest = (m) => new ApiError(400, m)
const forbidden = (m) => new ApiError(403, m)

// ----- Eventos SSE -----
// Mudancas sao acumuladas durante a acao e publicadas so no fim, na ordem em que ocorreram.
let pending = []
const clients = new Set() // { res, tournamentId, user }

const record = (event, data, tournamentId) => pending.push({ event, data, tournamentId })

function write(res, chunk) {
  try {
    res.write(chunk)
  } catch {
    /* cliente desconectou */
  }
}

function publish() {
  const changes = pending
  pending = []
  for (const change of changes) {
    for (const client of [...clients]) {
      if (client.tournamentId !== change.tournamentId) continue
      if (change.event === 'tournament-deleted') {
        client.res.end()
        clients.delete(client)
        continue
      }
      if (change.event === 'tournament-updated') {
        const t = tournaments.find((x) => x.id === change.tournamentId)
        if (!t || !isVisibleTo(t, client.user)) {
          client.res.end()
          clients.delete(client)
          continue
        }
        write(client.res, sse('tournament-updated', tournamentResponse(t, client.user)))
        continue
      }
      write(client.res, sse(change.event, change.data))
    }
  }
}

const sse = (event, data) => `event: ${event}\ndata: ${JSON.stringify(data)}\n\n`

setInterval(() => {
  for (const c of clients) write(c.res, ': keep-alive\n\n')
}, KEEP_ALIVE_MS).unref()

// ----- Helpers HTTP -----
const TOKEN_PREFIX = 'mock-token-'

const CORS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Methods': 'GET,POST,PUT,PATCH,DELETE,OPTIONS',
  'Access-Control-Allow-Headers': 'Content-Type,Authorization',
}

function send(res, status, body) {
  res.writeHead(status, { 'Content-Type': 'application/json', ...CORS })
  res.end(body === undefined ? '' : JSON.stringify(body))
}

function readBody(req) {
  return new Promise((resolve) => {
    let data = ''
    req.on('data', (chunk) => (data += chunk))
    req.on('end', () => {
      if (!data) return resolve(null)
      try {
        resolve(JSON.parse(data))
      } catch {
        resolve(null)
      }
    })
  })
}

// Usuario do token, ou null se ausente. Token invalido -> 401 sem corpo (como o framework).
function viewer(req) {
  const auth = req.headers['authorization']
  if (!auth) return null
  const prefix = 'Bearer ' + TOKEN_PREFIX
  const id = auth.startsWith(prefix) ? Number(auth.slice(prefix.length)) : NaN
  const user = users.find((u) => u.id === id)
  if (!user) throw new ApiError(401, undefined)
  return user
}

function requireUser(req) {
  const user = viewer(req)
  if (!user) throw new ApiError(401, undefined)
  return user
}

const publicUser = (u) => ({ id: u.id, name: u.name, email: u.email })
const normalizeEmail = (e) => String(e).trim().toLowerCase()

function match(pattern, path) {
  const p = pattern.split('/').filter(Boolean)
  const s = path.split('/').filter(Boolean)
  if (p.length !== s.length) return null
  const params = {}
  for (let i = 0; i < p.length; i++) {
    if (p[i].startsWith(':')) params[p[i].slice(1)] = decodeURIComponent(s[i])
    else if (p[i] !== s[i]) return null
  }
  return params
}

// ----- Validacao (mensagens "campo: msg; campo2: msg", ordenadas) -----
const blank = (v) => typeof v !== 'string' || v.trim() === ''

function validate(checks) {
  const errors = checks.filter(Boolean).sort()
  if (errors.length) throw badRequest(errors.join('; '))
}

function memberChecks(m, prefix = '') {
  return [
    blank(m?.name) && `${prefix}name: must not be blank`,
    typeof m?.name === 'string' && m.name.length > 255 && `${prefix}name: size must be between 0 and 255`,
    m?.role != null && typeof m.role === 'string' && m.role.trim() === '' && `${prefix}role: must not be blank`,
    typeof m?.role === 'string' && m.role.length > 255 && `${prefix}role: size must be between 0 and 255`,
  ]
}

const validVisibility = (v) => v === 'PUBLIC' || v === 'PRIVATE'
const isInt = (v) => Number.isInteger(v)
const positiveInt = (v) => isInt(v) && v > 0
const nonNegInt = (v) => isInt(v) && v >= 0
const given = (v) => v !== undefined && v !== null

// Regras opcionais de partida (criacao e edicao)
function ruleChecks(b) {
  return [
    given(b?.format) && b.format !== 'SINGLE_ELIMINATION' && 'format: must be SINGLE_ELIMINATION',
    given(b?.pointsPerWin) && !positiveInt(b.pointsPerWin) && 'pointsPerWin: must be greater than 0',
    given(b?.forfeitWinnerScore) && !nonNegInt(b.forfeitWinnerScore) && 'forfeitWinnerScore: must be greater than or equal to 0',
    given(b?.forfeitLoserScore) && !nonNegInt(b.forfeitLoserScore) && 'forfeitLoserScore: must be greater than or equal to 0',
    given(b?.tiebreakMode) && !['AUTOMATIC', 'MANUAL'].includes(b.tiebreakMode) && 'tiebreakMode: must be AUTOMATIC or MANUAL',
    given(b?.matchDurationSeconds) && !positiveInt(b.matchDurationSeconds) && 'matchDurationSeconds: must be greater than 0',
  ]
}

// ----- Torneio: visibilidade, papeis e respostas -----
const isCreator = (t, user) => !!user && t.ownerId === user.id
const isOwner = (t, user) => !!user && (t.ownerId === user.id || t.coOwnerIds.includes(user.id))
const isVisibleTo = (t, user) => t.visibility === 'PUBLIC' || isOwner(t, user)
const roleOf = (t, user) => (isCreator(t, user) ? 'CREATOR' : isOwner(t, user) ? 'CO_OWNER' : null)

const tournamentResponse = (t, user) => ({
  id: t.id,
  name: t.name,
  description: t.description,
  visibility: t.visibility,
  teamCountLimit: t.teamCountLimit,
  ownerId: t.ownerId,
  format: t.format,
  pointsPerWin: t.pointsPerWin,
  forfeitWinnerScore: t.forfeitWinnerScore,
  forfeitLoserScore: t.forfeitLoserScore,
  tiebreakMode: t.tiebreakMode,
  matchDurationSeconds: t.matchDurationSeconds,
  status: t.status,
  viewerRole: roleOf(t, user),
})

function getVisible(id, user) {
  const t = tournaments.find((x) => String(x.id) === String(id))
  if (!t || !isVisibleTo(t, user)) throw notFound(`Tournament ${id} not found.`)
  return t
}

function getOwned(id, user) {
  const t = getVisible(id, user)
  if (!isOwner(t, user)) throw forbidden(`User is not an owner of tournament ${id}.`)
  return t
}

function getCreated(id, user) {
  const t = getVisible(id, user)
  if (!isCreator(t, user)) throw forbidden(`User is not the creator of tournament ${id}.`)
  return t
}

function setStatus(t, status) {
  if (t.status === status) return
  t.status = status
  record('tournament-updated', null, t.id)
}

const teamsOf = (tid) => teams.filter((t) => t.tournamentId === tid)

function getTeam(tid, teamId) {
  const team = teams.find((x) => String(x.id) === String(teamId) && String(x.tournamentId) === String(tid))
  if (!team) throw notFound(`Team ${teamId} not found.`)
  return team
}

function getMember(team, memberId) {
  const m = members.find((x) => String(x.id) === String(memberId) && x.teamId === team.id)
  if (!m) throw notFound(`Member ${memberId} not found.`)
  return m
}

const nameTaken = (tid, name, exceptId) =>
  teams.some(
    (t) => t.tournamentId === tid && t.id !== exceptId && t.name.toLowerCase() === name.trim().toLowerCase(),
  )

const memberResponse = (m) => ({ id: m.id, teamId: m.teamId, name: m.name, role: m.role ?? null })

// ----- Partidas -----
const now = () => Date.now()

function newMatch(tournamentId, round, position, team1Id, team2Id) {
  return {
    id: nextId('match'),
    tournamentId,
    round,
    position,
    team1Id,
    team2Id,
    team1Score: 0,
    team2Score: 0,
    status: 'SCHEDULED',
    overtime: false,
    winnerId: null,
    resultType: null,
    durationSeconds: null,
    timerElapsedMs: 0,
    timerRunningSince: null,
    disqualifiedTeamId: null, // interno: nao vai na resposta
  }
}

const teamName = (id) => teams.find((t) => t.id === id)?.name ?? null

const matchResponse = (m) => ({
  id: m.id,
  tournamentId: m.tournamentId,
  round: m.round,
  position: m.position,
  team1Id: m.team1Id,
  team2Id: m.team2Id,
  team1Name: teamName(m.team1Id),
  team2Name: teamName(m.team2Id),
  team1Score: m.team1Score,
  team2Score: m.team2Score,
  status: m.status,
  overtime: m.overtime,
  winnerId: m.winnerId,
  resultType: m.resultType,
  durationSeconds: m.durationSeconds,
  timerElapsedMs: m.timerElapsedMs,
  timerRunningSince: m.timerRunningSince,
  serverTime: new Date().toISOString(),
})

const tournamentMatches = (tid) =>
  matches.filter((x) => x.tournamentId === tid).sort((a, b) => a.round - b.round || a.position - b.position)

const hasBracket = (tid) => matches.some((x) => x.tournamentId === tid)

function getMatch(tid, matchId) {
  const x = matches.find((y) => String(y.id) === String(matchId) && y.tournamentId === tid)
  if (!x) throw notFound(`Match ${matchId} not found.`)
  return x
}

const nextOf = (m) =>
  matches.find((x) => x.tournamentId === m.tournamentId && x.round === m.round + 1 && x.position === Math.floor(m.position / 2))

const slotOf = (m) => (m.position % 2 === 0 ? 'team1Id' : 'team2Id')

const inMatch = (m, teamId) => teamId != null && (m.team1Id === teamId || m.team2Id === teamId)

function freezeTimer(m) {
  if (m.timerRunningSince) {
    m.timerElapsedMs += now() - Date.parse(m.timerRunningSince)
    m.timerRunningSince = null
  }
}

// Encerra a partida: congela o cronometro e leva o vencedor para a proxima partida.
// Ordem dos eventos: proxima partida, torneio (se o status mudou) e a partida encerrada.
function finalize(m, winnerId, resultType, silent = false) {
  freezeTimer(m)
  m.status = 'FINISHED'
  m.winnerId = winnerId
  m.resultType = resultType
  const next = nextOf(m)
  if (next) {
    next[slotOf(m)] = winnerId
    if (!silent) record('match-updated', matchResponse(next), m.tournamentId)
  } else if (!silent) {
    setStatus(tournaments.find((t) => t.id === m.tournamentId), 'FINISHED')
  }
  if (!silent) record('match-updated', matchResponse(m), m.tournamentId)
}

// RN11: o placar registrado precisa refletir o vencedor
function applyDecision(m, t, winnerId, resultType) {
  const winnerIsTeam1 = m.team1Id === winnerId
  const w = winnerIsTeam1 ? m.team1Score : m.team2Score
  const l = winnerIsTeam1 ? m.team2Score : m.team1Score
  let ws = w
  let ls = l
  if (w <= l) {
    if (resultType === 'MANUAL' && w === l) {
      ws = w + 1
    } else {
      ws = t.forfeitWinnerScore
      ls = t.forfeitLoserScore
    }
  }
  m.team1Score = winnerIsTeam1 ? ws : ls
  m.team2Score = winnerIsTeam1 ? ls : ws
  // Decisao dos donos em partida agendada tambem inicia o torneio
  setStatus(t, t.status === 'SCHEDULED' ? 'IN_PROGRESS' : t.status)
  finalize(m, winnerId, resultType)
}

// Se a partida esta em prorrogacao (automatico) e o empate foi desfeito, encerra sozinha
function checkSuddenDeath(m, t) {
  if (m.overtime && m.status === 'IN_PROGRESS' && t.tiebreakMode === 'AUTOMATIC' && m.team1Score !== m.team2Score) {
    finalize(m, m.team1Score > m.team2Score ? m.team1Id : m.team2Id, 'SCORE')
  } else {
    record('match-updated', matchResponse(m), m.tournamentId)
  }
}

function requireInProgress(m) {
  if (m.status !== 'IN_PROGRESS') throw conflict('Match is not in progress.')
}

function requireDecidable(m, teamId) {
  validate([!isInt(teamId) && 'teamId: must not be null'])
  if (m.status === 'FINISHED') throw conflict('Match is already finished.')
  if (!m.team1Id || !m.team2Id) throw conflict('Match teams are not defined yet.')
  if (!inMatch(m, teamId)) throw badRequest('Team does not belong to this match.')
}

// ----- Chave (mata-mata simples) -----
function seedOrder(size) {
  let order = [1]
  while (order.length < size) {
    const total = order.length * 2
    order = order.flatMap((s) => [s, total + 1 - s])
  }
  return order
}

function shuffle(list) {
  const a = [...list]
  for (let i = a.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1))
    ;[a[i], a[j]] = [a[j], a[i]]
  }
  return a
}

function generateBracket(t) {
  const list = teamsOf(t.id)
  if (list.length < 2) throw conflict('At least 2 teams are required to generate the bracket.')
  const size = 2 ** Math.ceil(Math.log2(list.length))
  const rounds = Math.log2(size)
  const seeded = shuffle(list)
  const order = seedOrder(size)
  const slot = (seed) => seeded[seed - 1]?.id ?? null // seed > n => bye

  for (let round = 1; round <= rounds; round++) {
    for (let position = 0; position < size / 2 ** round; position++) {
      matches.push(
        newMatch(
          t.id,
          round,
          position,
          round === 1 ? slot(order[position * 2]) : null,
          round === 1 ? slot(order[position * 2 + 1]) : null,
        ),
      )
    }
  }
  for (const m of tournamentMatches(t.id).filter((x) => x.round === 1)) {
    if (!m.team1Id !== !m.team2Id) finalize(m, m.team1Id ?? m.team2Id, 'BYE', true)
  }
  record('bracket-changed', { tournamentId: t.id }, t.id)
}

function resetBracket(t) {
  for (let i = matches.length - 1; i >= 0; i--) if (matches[i].tournamentId === t.id) matches.splice(i, 1)
  record('bracket-changed', { tournamentId: t.id }, t.id)
  setStatus(t, 'SCHEDULED')
}

// ----- Ranking -----
function rankingFor(t) {
  const all = tournamentMatches(t.id)
  const final = all.length ? all[all.length - 1] : null
  const rows = teamsOf(t.id).map((team) => {
    const played = all.filter((x) => x.status === 'FINISHED' && x.resultType !== 'BYE' && inMatch(x, team.id))
    const wins = played.filter((x) => x.winnerId === team.id).length
    let pointsFor = 0
    let pointsAgainst = 0
    for (const x of played) {
      const mine = x.team1Id === team.id ? x.team1Score : x.team2Score
      const theirs = x.team1Id === team.id ? x.team2Score : x.team1Score
      pointsFor += mine
      pointsAgainst += theirs
    }
    const lost = played.some((x) => x.winnerId !== team.id)
    let status = 'ACTIVE'
    if (final?.status === 'FINISHED' && final.winnerId === team.id) status = 'CHAMPION'
    else if (all.some((x) => x.disqualifiedTeamId === team.id)) status = 'DISQUALIFIED'
    else if (lost) status = 'ELIMINATED'
    return {
      teamId: team.id,
      teamName: team.name,
      played: played.length,
      wins,
      losses: played.length - wins,
      pointsFor,
      pointsAgainst,
      scoreDiff: pointsFor - pointsAgainst,
      points: wins * t.pointsPerWin,
      status,
    }
  })
  rows.sort(
    (a, b) =>
      (b.status === 'CHAMPION') - (a.status === 'CHAMPION') ||
      b.points - a.points ||
      b.scoreDiff - a.scoreDiff ||
      b.pointsFor - a.pointsFor ||
      a.teamName.localeCompare(b.teamName),
  )
  return rows.map((r, i) => ({ position: i + 1, ...r }))
}

const bracketLocked = () => conflict('Bracket already generated; teams can no longer be added or removed.')

// Renomear time ou editar integrantes e proibido enquanto o time joga
function requireTeamIdle(team) {
  const playing = matches.some((x) => x.status === 'IN_PROGRESS' && inMatch(x, team.id))
  if (playing) throw conflict(`Team ${team.id} is in a match in progress.`)
}

// ----- Rotas -----
async function handle(req, path, url) {
  const method = req.method
  const body = method === 'GET' || method === 'DELETE' ? null : await readBody(req)
  pending = []
  let m

  // ---- Auth ----
  if (method === 'POST' && path === '/auth/register') {
    validate([
      blank(body?.name) && 'name: must not be blank',
      blank(body?.email) && 'email: must not be blank',
      !blank(body?.email) && !/^[^@\s]+@[^@\s]+$/.test(body.email) && 'email: must be a well-formed email address',
      (typeof body?.password !== 'string' || body.password.length < 8 || body.password.length > 72) &&
        'password: size must be between 8 and 72',
    ])
    const email = normalizeEmail(body.email)
    if (users.some((u) => u.email === email)) throw conflict('Email already registered.')
    return [201, publicUser(addUser(body.name, email, body.password))]
  }

  if (method === 'POST' && path === '/auth/login') {
    validate([blank(body?.email) && 'email: must not be blank', blank(body?.password) && 'password: must not be blank'])
    const u = users.find((x) => x.email === normalizeEmail(body.email) && x.password === body.password)
    if (!u) throw new ApiError(401, 'Invalid credentials.')
    return [200, { accessToken: TOKEN_PREFIX + u.id, tokenType: 'Bearer', expiresIn: 43200 }]
  }

  if (method === 'GET' && path === '/auth/me') {
    return [200, publicUser(requireUser(req))]
  }

  // ---- Torneios ----
  if (path === '/tournaments') {
    if (method === 'GET') {
      const user = viewer(req)
      const page = Number(url.searchParams.get('page') ?? 0)
      const size = Number(url.searchParams.get('size') ?? 20)
      validate([
        !(page >= 0) && 'page: must be greater than or equal to 0',
        !(size >= 1) && 'size: must be greater than or equal to 1',
        size > 100 && 'size: must be less than or equal to 100',
      ])
      const visible = tournaments.filter((t) => isVisibleTo(t, user))
      return [
        200,
        {
          content: visible.slice(page * size, page * size + size).map((t) => tournamentResponse(t, user)),
          page,
          size,
          totalElements: visible.length,
          totalPages: Math.ceil(visible.length / size),
        },
      ]
    }
    if (method === 'POST') {
      const user = requireUser(req)
      validate([
        blank(body?.name) && 'name: must not be blank',
        blank(body?.description) && 'description: must not be blank',
        !validVisibility(body?.visibility) && 'visibility: must not be null',
        !(isInt(body?.teamCountLimit) && body.teamCountLimit >= 2) && 'teamCountLimit: must be greater than or equal to 2',
        ...ruleChecks(body),
      ])
      const rules = Object.fromEntries(Object.keys(DEFAULTS).filter((k) => given(body[k])).map((k) => [k, body[k]]))
      const merged = { ...DEFAULTS, ...rules }
      if (merged.forfeitWinnerScore <= merged.forfeitLoserScore) {
        throw badRequest('Forfeit winner score must be greater than the loser score.')
      }
      const t = addTournament(user.id, {
        name: body.name,
        description: body.description,
        visibility: body.visibility,
        teamCountLimit: body.teamCountLimit,
        ...rules,
      })
      return [201, tournamentResponse(t, user)]
    }
  }

  if ((m = match('/tournaments/:id', path))) {
    if (method === 'GET') {
      const user = viewer(req)
      return [200, tournamentResponse(getVisible(m.id, user), user)]
    }

    if (method === 'PUT') {
      const user = requireUser(req)
      const t = getOwned(m.id, user)
      validate([
        given(body?.name) && blank(body.name) && 'name: must not be blank',
        given(body?.description) && blank(body.description) && 'description: must not be blank',
        given(body?.visibility) && !validVisibility(body.visibility) && 'visibility: must be PUBLIC or PRIVATE',
        given(body?.teamCountLimit) && !(isInt(body.teamCountLimit) && body.teamCountLimit >= 2) &&
          'teamCountLimit: must be greater than or equal to 2',
        ...ruleChecks(body),
      ])
      const next = { ...t }
      for (const k of ['name', 'description', 'visibility', 'teamCountLimit', ...Object.keys(DEFAULTS)]) {
        if (given(body[k])) next[k] = body[k]
      }
      if (next.forfeitWinnerScore <= next.forfeitLoserScore) {
        throw badRequest('Forfeit winner score must be greater than the loser score.')
      }
      // RN05: depois da chave, estas configuracoes ficam travadas
      if (hasBracket(t.id)) {
        const locked = ['teamCountLimit', 'format', 'pointsPerWin', 'forfeitWinnerScore', 'forfeitLoserScore', 'tiebreakMode']
        if (locked.some((k) => next[k] !== t[k])) {
          throw conflict('Bracket already generated; these settings can no longer be changed.')
        }
      }
      const count = teamsOf(t.id).length
      if (count > next.teamCountLimit) {
        throw conflict(`Team count limit ${next.teamCountLimit} is below the current team count ${count}.`)
      }
      Object.assign(t, next)
      record('tournament-updated', null, t.id)
      return [200, tournamentResponse(t, user)]
    }

    if (method === 'DELETE') {
      const t = getCreated(m.id, requireUser(req))
      for (const team of teamsOf(t.id)) {
        for (let j = members.length - 1; j >= 0; j--) if (members[j].teamId === team.id) members.splice(j, 1)
      }
      for (let i = matches.length - 1; i >= 0; i--) if (matches[i].tournamentId === t.id) matches.splice(i, 1)
      for (let i = teams.length - 1; i >= 0; i--) if (teams[i].tournamentId === t.id) teams.splice(i, 1)
      tournaments.splice(tournaments.indexOf(t), 1)
      record('tournament-deleted', null, t.id)
      return [204]
    }
  }

  // ---- Co-donos ----
  if ((m = match('/tournaments/:id/co-owners', path))) {
    if (method === 'GET') {
      const t = getOwned(m.id, requireUser(req))
      return [
        200,
        t.coOwnerIds.map((uid) => publicUser(users.find((u) => u.id === uid))),
      ]
    }
    if (method === 'POST') {
      const t = getCreated(m.id, requireUser(req))
      validate([
        blank(body?.email) && 'email: must not be blank',
        !blank(body?.email) && !/^[^@\s]+@[^@\s]+$/.test(body.email) && 'email: must be a well-formed email address',
      ])
      const target = users.find((u) => u.email === normalizeEmail(body.email))
      if (!target) throw notFound(`User ${body.email} not found.`)
      if (target.id === t.ownerId || t.coOwnerIds.includes(target.id)) {
        throw conflict('User already owns this tournament.')
      }
      t.coOwnerIds.push(target.id)
      record('tournament-updated', null, t.id)
      return [201, publicUser(target)]
    }
  }

  if ((m = match('/tournaments/:id/co-owners/:userId', path)) && method === 'DELETE') {
    const t = getCreated(m.id, requireUser(req))
    const idx = t.coOwnerIds.findIndex((uid) => String(uid) === m.userId)
    if (idx < 0) throw notFound(`Co-owner ${m.userId} not found.`)
    t.coOwnerIds.splice(idx, 1)
    // O co-dono removido pode perder acesso (torneio privado): o stream dele e encerrado
    record('tournament-updated', null, t.id)
    return [204]
  }

  // ---- Times ----
  if ((m = match('/tournaments/:id/teams', path))) {
    if (method === 'GET') {
      const t = getVisible(m.id, viewer(req))
      return [200, teamsOf(t.id)]
    }
    if (method === 'POST') {
      const t = getOwned(m.id, requireUser(req))
      if (hasBracket(t.id)) throw bracketLocked()
      const list = Array.isArray(body?.members) ? body.members : []
      validate([
        blank(body?.name) && 'name: must not be blank',
        typeof body?.name === 'string' && body.name.length > 255 && 'name: size must be between 0 and 255',
        list.length > 20 && 'members: size must be between 0 and 20',
        ...list.flatMap((mem, i) => memberChecks(mem, `members[${i}].`)),
      ])
      if (teamsOf(t.id).length >= t.teamCountLimit) throw conflict(`Tournament ${t.id} is full.`)
      if (nameTaken(t.id, body.name)) throw conflict(`Team name "${body.name}" is already taken in this tournament.`)
      const team = { id: nextId('team'), tournamentId: t.id, name: body.name }
      teams.push(team)
      const created = list.map((mem) => {
        const row = { id: nextId('member'), teamId: team.id, name: mem.name, role: mem.role ?? null }
        members.push(row)
        return memberResponse(row)
      })
      record('bracket-changed', { tournamentId: t.id }, t.id)
      return [201, { ...team, members: created }]
    }
  }

  if ((m = match('/tournaments/:id/teams/:teamId', path))) {
    if (method === 'GET') {
      const t = getVisible(m.id, viewer(req))
      return [200, getTeam(t.id, m.teamId)]
    }
    if (method === 'PUT') {
      const t = getOwned(m.id, requireUser(req))
      const team = getTeam(t.id, m.teamId)
      validate([
        blank(body?.name) && 'name: must not be blank',
        typeof body?.name === 'string' && body.name.length > 255 && 'name: size must be between 0 and 255',
      ])
      requireTeamIdle(team)
      if (nameTaken(t.id, body.name, team.id)) {
        throw conflict(`Team name "${body.name}" is already taken in this tournament.`)
      }
      team.name = body.name
      record('bracket-changed', { tournamentId: t.id }, t.id)
      return [200, team]
    }
    if (method === 'DELETE') {
      const t = getOwned(m.id, requireUser(req))
      const team = getTeam(t.id, m.teamId)
      if (hasBracket(t.id)) throw bracketLocked()
      for (let j = members.length - 1; j >= 0; j--) if (members[j].teamId === team.id) members.splice(j, 1)
      teams.splice(teams.indexOf(team), 1)
      record('bracket-changed', { tournamentId: t.id }, t.id)
      return [204]
    }
  }

  // ---- Integrantes ----
  if ((m = match('/tournaments/:id/teams/:teamId/members', path))) {
    if (method === 'GET') {
      const t = getVisible(m.id, viewer(req))
      const team = getTeam(t.id, m.teamId)
      return [200, members.filter((x) => x.teamId === team.id).map(memberResponse)]
    }
    if (method === 'POST') {
      const t = getOwned(m.id, requireUser(req))
      const team = getTeam(t.id, m.teamId)
      validate(memberChecks(body))
      requireTeamIdle(team)
      const row = { id: nextId('member'), teamId: team.id, name: body.name, role: body.role ?? null }
      members.push(row)
      return [201, memberResponse(row)]
    }
  }

  if ((m = match('/tournaments/:id/teams/:teamId/members/:memberId', path))) {
    if (method === 'GET') {
      const t = getVisible(m.id, viewer(req))
      return [200, memberResponse(getMember(getTeam(t.id, m.teamId), m.memberId))]
    }
    if (method === 'PUT') {
      const t = getOwned(m.id, requireUser(req))
      const team = getTeam(t.id, m.teamId)
      const row = getMember(team, m.memberId)
      validate(memberChecks(body))
      requireTeamIdle(team)
      row.name = body.name
      row.role = body.role ?? null // substituicao total
      return [200, memberResponse(row)]
    }
    if (method === 'DELETE') {
      const t = getOwned(m.id, requireUser(req))
      const team = getTeam(t.id, m.teamId)
      const row = getMember(team, m.memberId)
      requireTeamIdle(team)
      members.splice(members.indexOf(row), 1)
      return [204]
    }
  }

  // ---- Chave ----
  if ((m = match('/tournaments/:id/bracket', path))) {
    if (method === 'POST') {
      const t = getOwned(m.id, requireUser(req))
      if (hasBracket(t.id)) throw conflict('Bracket already generated.')
      generateBracket(t)
      return [201, tournamentMatches(t.id).map(matchResponse)]
    }
    if (method === 'DELETE') {
      const t = getOwned(m.id, requireUser(req))
      if (!hasBracket(t.id)) throw conflict('Bracket has not been generated.')
      resetBracket(t)
      return [204]
    }
  }

  // ---- Partidas (leitura) ----
  if ((m = match('/tournaments/:id/matches', path)) && method === 'GET') {
    const t = getVisible(m.id, viewer(req))
    return [200, tournamentMatches(t.id).map(matchResponse)]
  }

  if ((m = match('/tournaments/:id/matches/:matchId', path)) && method === 'GET') {
    const t = getVisible(m.id, viewer(req))
    return [200, matchResponse(getMatch(t.id, m.matchId))]
  }

  // ---- Partidas (controle dos donos) ----
  if ((m = match('/tournaments/:id/matches/:matchId/:action', path)) && ['POST', 'PATCH', 'PUT'].includes(method)) {
    return matchAction(req, method, m, body)
  }
  if ((m = match('/tournaments/:id/matches/:matchId/:group/:action', path)) && method === 'POST') {
    return matchAction(req, method, { ...m, action: `${m.group}/${m.action}` }, body)
  }

  // ---- Ranking ----
  if ((m = match('/tournaments/:id/ranking', path)) && method === 'GET') {
    const t = getVisible(m.id, viewer(req))
    return [200, rankingFor(t)]
  }

  return [404, { status: 404, message: `Route not found: ${method} ${path}` }]
}

function matchAction(req, method, m, body) {
  const key = `${method} ${m.action}`
  const known = [
    'POST start',
    'PATCH score',
    'POST score/increment',
    'POST finish',
    'POST winner',
    'POST disqualify',
    'PUT result',
    'POST timer/pause',
    'POST timer/resume',
  ]
  if (!known.includes(key)) return [404, { status: 404, message: `Route not found: ${key}` }]

  const t = getOwned(m.id, requireUser(req))
  const x = getMatch(t.id, m.matchId)

  switch (key) {
    case 'POST start': {
      if (x.status !== 'SCHEDULED') throw conflict('Match is not scheduled.')
      if (!x.team1Id || !x.team2Id) throw conflict('Match teams are not defined yet.')
      x.status = 'IN_PROGRESS'
      x.durationSeconds = t.matchDurationSeconds
      x.timerElapsedMs = 0
      x.timerRunningSince = new Date().toISOString()
      setStatus(t, t.status === 'SCHEDULED' ? 'IN_PROGRESS' : t.status)
      record('match-updated', matchResponse(x), t.id)
      return [200, matchResponse(x)]
    }

    case 'PATCH score': {
      validate([
        !nonNegInt(body?.team1Score) && 'team1Score: must be greater than or equal to 0',
        !nonNegInt(body?.team2Score) && 'team2Score: must be greater than or equal to 0',
      ])
      requireInProgress(x)
      x.team1Score = body.team1Score
      x.team2Score = body.team2Score
      checkSuddenDeath(x, t)
      return [200, matchResponse(x)]
    }

    case 'POST score/increment': {
      validate([!isInt(body?.teamId) && 'teamId: must not be null', !isInt(body?.delta) && 'delta: must not be null'])
      if (!inMatch(x, body.teamId)) throw badRequest('Team does not belong to this match.')
      requireInProgress(x)
      const field = x.team1Id === body.teamId ? 'team1Score' : 'team2Score'
      if (x[field] + body.delta < 0) throw conflict('Score cannot be negative.')
      x[field] += body.delta
      checkSuddenDeath(x, t)
      return [200, matchResponse(x)]
    }

    case 'POST finish': {
      requireInProgress(x)
      if (x.team1Score === x.team2Score) {
        // RN10
        if (t.tiebreakMode === 'MANUAL') {
          throw conflict('Match is tied; adjust the score or declare a winner.')
        }
        x.overtime = true
        record('match-updated', matchResponse(x), t.id)
        return [200, matchResponse(x)]
      }
      finalize(x, x.team1Score > x.team2Score ? x.team1Id : x.team2Id, 'SCORE')
      return [200, matchResponse(x)]
    }

    case 'POST winner': {
      requireDecidable(x, body?.teamId)
      applyDecision(x, t, body.teamId, 'MANUAL')
      return [200, matchResponse(x)]
    }

    case 'POST disqualify': {
      requireDecidable(x, body?.teamId)
      const winnerId = x.team1Id === body.teamId ? x.team2Id : x.team1Id
      x.disqualifiedTeamId = body.teamId
      applyDecision(x, t, winnerId, 'DISQUALIFICATION')
      return [200, matchResponse(x)]
    }

    case 'PUT result': {
      validate([
        !isInt(body?.winnerId) && 'winnerId: must not be null',
        !nonNegInt(body?.team1Score) && 'team1Score: must be greater than or equal to 0',
        !nonNegInt(body?.team2Score) && 'team2Score: must be greater than or equal to 0',
      ])
      if (x.status !== 'FINISHED') throw conflict('Match is not finished.')
      if (x.resultType === 'BYE') throw conflict('A bye match cannot be corrected.')
      const next = nextOf(x)
      if (next && next.status !== 'SCHEDULED') {
        throw conflict('The next match has already started; the result can no longer be corrected.')
      }
      if (!inMatch(x, body.winnerId)) throw badRequest('Team does not belong to this match.')
      const winnerScore = x.team1Id === body.winnerId ? body.team1Score : body.team2Score
      const loserScore = x.team1Id === body.winnerId ? body.team2Score : body.team1Score
      if (winnerScore <= loserScore) throw badRequest('The winner must have a higher score than the opponent.')

      if (next && body.winnerId !== x.winnerId) {
        next[slotOf(x)] = body.winnerId
        record('match-updated', matchResponse(next), t.id)
      }
      x.team1Score = body.team1Score
      x.team2Score = body.team2Score
      x.winnerId = body.winnerId
      x.resultType = 'MANUAL'
      x.disqualifiedTeamId = null
      record('match-updated', matchResponse(x), t.id)
      return [200, matchResponse(x)]
    }

    case 'POST timer/pause': {
      requireInProgress(x)
      if (!x.timerRunningSince) throw conflict('Timer is already paused.')
      freezeTimer(x)
      record('match-updated', matchResponse(x), t.id)
      return [200, matchResponse(x)]
    }

    case 'POST timer/resume': {
      requireInProgress(x)
      if (x.timerRunningSince) throw conflict('Timer is already running.')
      x.timerRunningSince = new Date().toISOString()
      record('match-updated', matchResponse(x), t.id)
      return [200, matchResponse(x)]
    }
  }
  return [404, { status: 404, message: 'Route not found' }]
}

function openStream(req, res, tournamentId) {
  const user = viewer(req)
  getVisible(tournamentId, user)
  res.writeHead(200, {
    'Content-Type': 'text/event-stream',
    'Cache-Control': 'no-cache',
    Connection: 'keep-alive',
    'X-Accel-Buffering': 'no',
    ...CORS,
  })
  write(res, ': connected\n\n')
  const client = { res, tournamentId: Number(tournamentId), user }
  clients.add(client)
  req.on('close', () => clients.delete(client))
}

const server = createServer(async (req, res) => {
  if (req.method === 'OPTIONS') {
    res.writeHead(204, CORS)
    return res.end()
  }

  const url = new URL(req.url, `http://localhost:${PORT}`)
  let path = url.pathname
  if (path.startsWith('/api')) path = path.slice(4) || '/'

  try {
    const events = req.method === 'GET' && match('/tournaments/:id/events', path)
    if (events) return openStream(req, res, events.id)

    const [status, body] = await handle(req, path, url)
    publish()
    send(res, status, body)
  } catch (e) {
    pending = []
    if (e instanceof ApiError) {
      // 401 do framework de seguranca nao tem corpo
      return send(res, e.status, e.message ? { status: e.status, message: e.message } : undefined)
    }
    console.error(e)
    send(res, 500, { status: 500, message: 'Internal server error.' })
  }
})

server.listen(PORT, () => {
  console.log(`\n  Mock API BrakIt rodando em http://localhost:${PORT}/api`)
  console.log('  Logins de teste (senha 12345678): demo@brakit.com, outro@brakit.com\n')
})
