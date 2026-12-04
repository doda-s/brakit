# BrakIt - Frontend

React 18 + TypeScript + Vite + Tailwind. Consome a API `brakit-api` (Quarkus) em `/api`.
Contrato e regras: `docs/requirements.md` (na raiz do repositório).

## Rodar

Requisito: Node 18+ (`npm install` na primeira vez).

### 1. Com dados mockados (sem Java, Docker nem banco)

```bash
npm install
npm run dev:mock
```

Sobe a API de mentira em `http://localhost:8080/api` e o front em `http://localhost:5173`.
Logins de teste (senha `12345678`): `demo@brakit.com` (criador do torneio de exemplo) e
`outro@brakit.com` (útil para testar co-donos). Também dá para criar contas pela tela.
Os dados ficam em memória e somem ao reiniciar. Para trocar a porta: `MOCK_PORT=8091`
(o proxy do Vite aponta para 8080; só mude isso se for rodar o mock isolado).

O mock implementa o mesmo contrato do backend: visibilidade, co-donos, travas após gerar a chave,
prorrogação com morte súbita, W.O., correção de resultado, cronômetro, ranking e eventos SSE.

### 2. Com o backend real

Suba o backend na porta 8080 e rode apenas o front:

```bash
npm run dev
```

O Vite repassa `/api` para `http://localhost:8080` (ver `vite.config.ts`), então não há CORS
em desenvolvimento. O backend precisa de Java 21, PostgreSQL e da configuração de JWT
(`brakit-api/src/main/resources/application.properties`). Na raiz há um `docker-compose.yml`
que sobe banco, API e front. Estes passos do backend real não foram executados ao montar este README
(a máquina não tinha Java), então confirme-os na sua.

Variáveis (`.env`, opcional; o padrão já é `/api`):

| Variável | Padrão | Uso |
|---|---|---|
| `VITE_API_URL` | `/api` | Base da API. Use uma URL absoluta só se o backend liberar CORS |

## Verificações

```bash
npx tsc --noEmit          # tipos
npm run lint              # eslint
npm run build             # build de produção

# Contrato do mock (com o mock rodando em outra porta):
MOCK_PORT=8091 node scripts/mock-server.mjs     # terminal 1
MOCK_PORT=8091 node scripts/mock-selftest.mjs   # terminal 2: regras da API
MOCK_PORT=8092 node scripts/mock-server.mjs     # terminal 1
MOCK_PORT=8092 node scripts/sse-client-check.mjs  # terminal 2: cliente SSE com Authorization
```

No PowerShell use `$env:MOCK_PORT=8091; node ...`.

## Telas

| Rota | Quem | O que faz |
|---|---|---|
| `/dashboard` | todos | Lista torneios visíveis (públicos e os seus), com status e papel |
| `/tournaments/create` | logado | Cria torneio com as regras das partidas |
| `/tournaments/:id` | quem pode ver | Times, chaveamento, ranking e (donos) co-donos; atualiza em tempo real |
| `/tournaments/:id/edit` | donos | Edita dados; limite de times e regras ficam travados após a chave |
| `/tournaments/:id/teams/create`, `/teams/:teamId` | donos | Cria time com integrantes; renomeia; gerencia integrantes |
| `/tournaments/:id/arbiter` | donos | Painel de controle das partidas |
| `/preview/bracket/:id`, `/preview/ranking/:id`, `/preview/round/:id` | públicos | Telões |

Donos = criador e co-donos (`viewerRole` vindo da API). Só o criador exclui o torneio e gerencia co-donos.

### Painel de controle (partidas)

Iniciar (precisa dos dois times), placar com +/- ou valor exato, pausar e retomar cronômetro, encerrar
pelo placar, vitória manual, desclassificar ou registrar desistência (W.O.) e corrigir resultado enquanto a
próxima partida não começou. Empate ao encerrar: no modo automático a partida entra em prorrogação com
morte súbita; no manual o encerramento é recusado.

## Tempo real

`src/hooks/useTournamentLive.ts` carrega torneio, partidas e ranking e depois segue o stream SSE
`GET /api/tournaments/:id/events` (`src/lib/events.ts`, pacote `eventsource`, que envia o `Authorization`).
Ao (re)conectar recarrega partidas e ranking, pois eventos perdidos não são reenviados. Se o servidor
encerra o stream e a reconexão recebe 404, a tela mostra que o torneio não está mais disponível.

O cronômetro (`src/lib/timer.ts`) é calculado a partir de `timerElapsedMs`, `timerRunningSince` e
`serverTime`, nunca por um contador local.

## Estrutura

```
src/
  lib/        api (axios), services (endpoints), events (SSE), timer, rules, bracket, errors
  hooks/      useAuth, useTournamentLive, useNow
  components/ ui/ (shadcn) e custom/ (BracketView, RankingTable, MatchControlCard, MatchClock, ...)
  pages/      uma por rota
scripts/      mock-server.mjs, dev-mock.mjs, mock-selftest.mjs, sse-client-check.mjs
```

> Os arquivos `GUIDE.md`, `QUICKSTART.md`, `SETUP.md` e `SUMMARY.md` descrevem uma versão anterior do
> front e estão desatualizados; use este README.
