// Verifica o cliente SSE do front (pacote `eventsource` + fetch com Authorization) contra o mock:
//   MOCK_PORT=8092 node scripts/mock-server.mjs   (em outro terminal)
//   MOCK_PORT=8092 node scripts/sse-client-check.mjs
import { EventSource } from 'eventsource'

const base = `http://localhost:${process.env.MOCK_PORT || 8092}/api`
let failures = 0
const check = (name, cond, extra = '') => {
  if (!cond) failures++
  console.log(`${cond ? 'ok  ' : 'FAIL'} ${name}${cond ? '' : ' ' + extra}`)
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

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

// Mesma montagem de src/lib/events.ts
function open(tournamentId, token) {
  const log = { opens: 0, errors: [], events: [] }
  const source = new EventSource(`${base}/tournaments/${tournamentId}/events`, {
    fetch: (input, init) =>
      fetch(input, { ...init, headers: { ...init?.headers, ...(token ? { Authorization: `Bearer ${token}` } : {}) } }),
  })
  source.addEventListener('open', () => log.opens++)
  source.addEventListener('error', (e) => log.errors.push(e.code))
  for (const name of ['match-updated', 'bracket-changed', 'tournament-updated']) {
    source.addEventListener(name, (e) => log.events.push({ name, data: JSON.parse(e.data) }))
  }
  return { source, log }
}

const login = async (email) => (await call('POST', '/auth/login', { email, password: '12345678' })).j.accessToken
const demo = await login('demo@brakit.com')

const created = await call(
  'POST',
  '/tournaments',
  { name: 'SSE', description: 'd', visibility: 'PRIVATE', teamCountLimit: 2 },
  demo,
)
const T = created.j.id

// Anonimo no privado: 404 e sem nova tentativa
const anon = open(T, null)
await sleep(600)
check('privado sem token: erro 404', anon.log.errors.includes(404), JSON.stringify(anon.log))
check('privado sem token: nao abre', anon.log.opens === 0)
anon.source.close()

// Dono com token: abre e recebe eventos
const owner = open(T, demo)
await sleep(400)
check('dono abre o stream do torneio privado', owner.log.opens === 1, JSON.stringify(owner.log))

for (const n of ['A', 'B']) await call('POST', `/tournaments/${T}/teams`, { name: n }, demo)
await sleep(200)
check('bracket-changed ao criar time', owner.log.events.some((e) => e.name === 'bracket-changed'))

await call('POST', `/tournaments/${T}/bracket`, null, demo)
await sleep(200)
const match = (await call('GET', `/tournaments/${T}/matches`, null, demo)).j[0]
await call('POST', `/tournaments/${T}/matches/${match.id}/start`, null, demo)
await sleep(200)
const names = owner.log.events.map((e) => e.name)
check('tournament-updated (IN_PROGRESS) e match-updated ao iniciar', names.includes('tournament-updated') && names.includes('match-updated'), names.join(','))
const upd = owner.log.events.filter((e) => e.name === 'match-updated').pop()
check('match-updated traz Match completa com cronometro', upd.data.status === 'IN_PROGRESS' && upd.data.timerRunningSince && upd.data.serverTime, JSON.stringify(upd))

// Ordem ao encerrar: proxima partida (nenhuma, e a final), torneio e partida encerrada
owner.log.events.length = 0
await call('POST', `/tournaments/${T}/matches/${match.id}/winner`, { teamId: match.team1Id }, demo)
await sleep(250)
const order = owner.log.events.map((e) => e.name)
check('ao encerrar a final: tournament-updated antes do match-updated', order.join(',') === 'tournament-updated,match-updated', order.join(','))

// Perde acesso: torneio vira privado para um co-dono removido -> stream encerrado
const outro = await login('outro@brakit.com')
await call('POST', `/tournaments/${T}/co-owners`, { email: 'outro@brakit.com' }, demo)
const coOwner = open(T, outro)
await sleep(300)
check('co-dono abre o stream', coOwner.log.opens === 1)
await call('DELETE', `/tournaments/${T}/co-owners/${(await call('GET', `/tournaments/${T}/co-owners`, null, demo)).j[0].id}`, null, demo)
// O servidor encerra o stream; o cliente reconecta apos o intervalo padrao (~3 s) e a reconexao recebe 404
await sleep(5000)
check('co-dono removido de torneio privado: stream encerra', coOwner.log.errors.length >= 1, JSON.stringify(coOwner.log))
check('...e a reconexao recebe 404 (o front mostra "torneio indisponivel")', coOwner.log.errors.includes(404), JSON.stringify(coOwner.log))

owner.source.close()
coOwner.source.close()
console.log(failures === 0 ? '\nTudo certo.' : `\n${failures} falha(s).`)
process.exit(failures === 0 ? 0 : 1)
