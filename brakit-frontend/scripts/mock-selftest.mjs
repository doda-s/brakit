// Teste de fumaça do mock contra o contrato (rode com o mock em MOCK_PORT=8091):
//   node scripts/mock-selftest.mjs
const base = `http://localhost:${process.env.MOCK_PORT || 8091}/api`
let failures = 0

const call = async (method, path, body, token) => {
  const res = await fetch(base + path, {
    method,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  })
  let json = null
  try {
    json = await res.json()
  } catch {
    /* sem corpo */
  }
  return { s: res.status, j: json }
}

const check = (name, cond, extra = '') => {
  if (!cond) failures++
  console.log(`${cond ? 'ok  ' : 'FAIL'} ${name}${cond ? '' : ' ' + extra}`)
}

const login = async (email) => (await call('POST', '/auth/login', { email, password: '12345678' })).j.accessToken
const demo = await login('demo@brakit.com')
const other = await login('outro@brakit.com')

// --- torneio com regras novas ---
let r = await call('POST', '/tournaments', { name: 'T', description: 'd', visibility: 'PRIVATE', teamCountLimit: 1 }, demo)
check('limite minimo 2 (400)', r.s === 400, JSON.stringify(r))
r = await call('POST', '/tournaments', { name: 'T', description: 'd', visibility: 'PRIVATE', teamCountLimit: 4, forfeitWinnerScore: 1, forfeitLoserScore: 1 }, demo)
check('W.O. invalido (400)', r.s === 400)
r = await call('POST', '/tournaments', { name: 'T', description: 'd', visibility: 'PRIVATE', teamCountLimit: 4, tiebreakMode: 'MANUAL', matchDurationSeconds: 60 }, demo)
check('cria torneio', r.s === 201 && r.j.viewerRole === 'CREATOR' && r.j.status === 'SCHEDULED' && r.j.pointsPerWin === 3, JSON.stringify(r.j))
const T = r.j.id
check('privado: terceiro 404', (await call('GET', `/tournaments/${T}`, null, other)).s === 404)
check('privado: anonimo 404', (await call('GET', `/tournaments/${T}`)).s === 404)

// --- co-donos ---
check('co-dono: nao-criador 404 (privado)', (await call('POST', `/tournaments/${T}/co-owners`, { email: 'outro@brakit.com' }, other)).s === 404)
r = await call('POST', `/tournaments/${T}/co-owners`, { email: 'outro@brakit.com' }, demo)
check('add co-dono', r.s === 201 && r.j.email === 'outro@brakit.com', JSON.stringify(r))
check('co-dono duplicado 409', (await call('POST', `/tournaments/${T}/co-owners`, { email: 'outro@brakit.com' }, demo)).s === 409)
check('criador como co-dono 409', (await call('POST', `/tournaments/${T}/co-owners`, { email: 'demo@brakit.com' }, demo)).s === 409)
check('email inexistente 404', (await call('POST', `/tournaments/${T}/co-owners`, { email: 'x@y.z' }, demo)).s === 404)
r = await call('GET', `/tournaments/${T}`, null, other)
check('co-dono enxerga privado, viewerRole CO_OWNER', r.s === 200 && r.j.viewerRole === 'CO_OWNER')
check('co-dono lista co-donos', (await call('GET', `/tournaments/${T}/co-owners`, null, other)).s === 200)
check('co-dono nao deleta (403)', (await call('DELETE', `/tournaments/${T}`, null, other)).s === 403)
check('co-dono nao gerencia co-donos (403)', (await call('DELETE', `/tournaments/${T}/co-owners/1`, null, other)).s === 403)

// --- times e chave ---
for (const n of ['A', 'B', 'C']) await call('POST', `/tournaments/${T}/teams`, { name: n }, other)
r = await call('POST', `/tournaments/${T}/bracket`, null, other)
check('co-dono gera chave (3 times -> 3 partidas, 1 bye)', r.s === 201 && r.j.length === 3 && r.j.filter((m) => m.resultType === 'BYE').length === 1, JSON.stringify(r.j))
check('time bloqueado apos chave (409)', (await call('POST', `/tournaments/${T}/teams`, { name: 'Z' }, demo)).s === 409)
check('trava de config (409)', (await call('PUT', `/tournaments/${T}`, { pointsPerWin: 5 }, demo)).s === 409)
check('nome editavel apos chave', (await call('PUT', `/tournaments/${T}`, { name: 'T2' }, demo)).s === 200)

const list = async () => (await call('GET', `/tournaments/${T}/matches`, null, demo)).j
let ms = await list()
const real = ms.find((m) => m.round === 1 && m.resultType !== 'BYE')
const M = `/tournaments/${T}/matches/${real.id}`

check('placar fora de andamento 409', (await call('PATCH', `${M}/score`, { team1Score: 1, team2Score: 0 }, demo)).s === 409)
r = await call('POST', `${M}/start`, null, demo)
check('start: IN_PROGRESS + cronometro correndo + duracao 60', r.s === 200 && r.j.status === 'IN_PROGRESS' && r.j.timerRunningSince && r.j.durationSeconds === 60, JSON.stringify(r.j))
check('torneio virou IN_PROGRESS', (await call('GET', `/tournaments/${T}`, null, demo)).j.status === 'IN_PROGRESS')
check('renomear time em jogo 409', (await call('PUT', `/tournaments/${T}/teams/${real.team1Id}`, { name: 'Novo' }, demo)).s === 409)
r = await call('POST', `${M}/timer/pause`, null, demo)
check('pause: timerRunningSince null', r.s === 200 && r.j.timerRunningSince === null)
check('pause de novo 409', (await call('POST', `${M}/timer/pause`, null, demo)).s === 409)
check('resume', (await call('POST', `${M}/timer/resume`, null, demo)).j.timerRunningSince !== null)
check('resume de novo 409', (await call('POST', `${M}/timer/resume`, null, demo)).s === 409)
check('incremento negativo 409', (await call('POST', `${M}/score/increment`, { teamId: real.team1Id, delta: -1 }, demo)).s === 409)
check('increment time fora 400', (await call('POST', `${M}/score/increment`, { teamId: 99999, delta: 1 }, demo)).s === 400)
await call('POST', `${M}/score/increment`, { teamId: real.team1Id, delta: 2 }, demo)
await call('PATCH', `${M}/score`, { team1Score: 2, team2Score: 2 }, demo)
check('finish empate manual 409', (await call('POST', `${M}/finish`, null, demo)).s === 409)

// modo automatico: prorrogacao + morte subita
r = await call('POST', '/tournaments', { name: 'Auto', description: 'd', visibility: 'PUBLIC', teamCountLimit: 2 }, demo)
const A = r.j.id
for (const n of ['X', 'Y']) await call('POST', `/tournaments/${A}/teams`, { name: n }, demo)
await call('POST', `/tournaments/${A}/bracket`, null, demo)
const am = (await call('GET', `/tournaments/${A}/matches`)).j[0]
const AM = `/tournaments/${A}/matches/${am.id}`
await call('POST', `${AM}/start`, null, demo)
r = await call('POST', `${AM}/finish`, null, demo)
check('empate automatico: prorrogacao', r.s === 200 && r.j.overtime === true && r.j.status === 'IN_PROGRESS', JSON.stringify(r.j))
r = await call('POST', `${AM}/score/increment`, { teamId: am.team2Id, delta: 1 }, demo)
check('morte subita encerra sozinha', r.j.status === 'FINISHED' && r.j.winnerId === am.team2Id && r.j.overtime === true && r.j.resultType === 'SCORE', JSON.stringify(r.j))
check('torneio FINISHED', (await call('GET', `/tournaments/${A}`)).j.status === 'FINISHED')
check('campeao no ranking', (await call('GET', `/tournaments/${A}/ranking`)).j[0].status === 'CHAMPION')
// correcao da final
r = await call('PUT', `${AM}/result`, { winnerId: am.team1Id, team1Score: 5, team2Score: 1 }, demo)
check('corrigir final troca campeao', r.s === 200 && r.j.winnerId === am.team1Id && r.j.resultType === 'MANUAL', JSON.stringify(r.j))
check('correcao incoerente 400', (await call('PUT', `${AM}/result`, { winnerId: am.team1Id, team1Score: 1, team2Score: 1 }, demo)).s === 400)
check('torneio segue FINISHED', (await call('GET', `/tournaments/${A}`)).j.status === 'FINISHED')

// --- continua torneio T: vitoria manual (RN11) e W.O. ---
await call('PATCH', `${M}/score`, { team1Score: 3, team2Score: 3 }, demo)
r = await call('POST', `${M}/winner`, { teamId: real.team2Id }, demo)
check('vitoria manual com empate: +1', r.s === 200 && r.j.resultType === 'MANUAL' && r.j.team2Score === 4 && r.j.team1Score === 3, JSON.stringify(r.j))
ms = await list()
let final = ms.find((m) => m.round === 2)
check('vencedor avancou para a final', final.team1Id === real.team2Id || final.team2Id === real.team2Id)
check('correcao da 1a rodada bloqueada com final decidida? (final ainda agendada: permitida)', (await call('PUT', M.replace(/\/matches\/.*/, `/matches/${real.id}/result`), { winnerId: real.team1Id, team1Score: 9, team2Score: 1 }, demo)).s === 200)
check('proxima partida recebeu o novo vencedor', (await list()).find((m) => m.round === 2).team1Id === real.team1Id || (await list()).find((m) => m.round === 2).team2Id === real.team1Id)
final = (await list()).find((m) => m.round === 2)
r = await call('POST', `/tournaments/${T}/matches/${final.id}/disqualify`, { teamId: final.team1Id }, demo)
check('W.O. decide a final com placar 3x0 do torneio', r.s === 200 && r.j.resultType === 'DISQUALIFICATION' && Math.max(r.j.team1Score, r.j.team2Score) === 3, JSON.stringify(r.j))
const rank = (await call('GET', `/tournaments/${T}/ranking`, null, demo)).j
check('ranking: campeao 1o e um DISQUALIFIED', rank[0].status === 'CHAMPION' && rank.some((x) => x.status === 'DISQUALIFIED'), JSON.stringify(rank.map((x) => x.status)))
check('reset volta SCHEDULED', (await call('DELETE', `/tournaments/${T}/bracket`, null, demo)).s === 204 && (await call('GET', `/tournaments/${T}`, null, demo)).j.status === 'SCHEDULED')

// --- SSE ---
const events = []
const ctrl = new AbortController()
const sseRes = await fetch(`${base}/tournaments/${A}/events`, { signal: ctrl.signal })
check('SSE abre (text/event-stream)', sseRes.status === 200 && sseRes.headers.get('content-type').includes('event-stream'))
const reader = sseRes.body.getReader()
;(async () => {
  const dec = new TextDecoder()
  try {
    for (;;) {
      const { value, done } = await reader.read()
      if (done) return events.push('END')
      events.push(dec.decode(value))
    }
  } catch {
    /* abortado */
  }
})()
await new Promise((res) => setTimeout(res, 150))
await call('DELETE', `/tournaments/${A}/bracket`, null, demo)
await new Promise((res) => setTimeout(res, 150))
const text = events.join('')
check('SSE: bracket-changed + tournament-updated', text.includes('event: bracket-changed') && text.includes('event: tournament-updated'), text)
await call('DELETE', `/tournaments/${A}`, null, demo)
await new Promise((res) => setTimeout(res, 150))
check('SSE: stream encerra ao deletar torneio', events.includes('END'))
ctrl.abort()

console.log(failures === 0 ? '\nTudo certo.' : `\n${failures} falha(s).`)
process.exit(failures === 0 ? 0 : 1)
