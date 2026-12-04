# BrakIt: pendências da aplicação

Auditoria feita na branch `feature/front-integration` (já com a `origin/main` mesclada),
comparando o código com `docs/requirements.md` e com o contrato da API (PDF do Pedro, de 15/11/2026).

## 1. Leia primeiro: o que foi e o que não foi verificado

| Item | Situação |
|---|---|
| Front compila, lint e build | Verificado: `tsc`, `npm run lint` (script oficial) e `vite build` passam |
| Front contra o **mock** | Verificado por script: 46 checagens de regras (`scripts/mock-selftest.mjs`) e cliente SSE com `Authorization` (`scripts/sse-client-check.mjs`) |
| Front contra o **backend real** | **Nunca executado.** Não havia Java na máquina. Todo o contrato foi conferido lendo o código Java e o PDF, não rodando |
| Telas no **navegador** | **Nunca abertas.** Nenhum fluxo de clique, layout, responsividade ou acessibilidade foi visto por uma pessoa nem por teste automatizado |
| Testes do backend (12 classes de teste e 2 de apoio) | Existem, **não foram executados** |
| Documentação de como rodar com Java | Fica com o time de backend (decisão sua) |

Consequência: o maior risco hoje é de integração e de uso real, não de compilação. O item 5 traz um roteiro para fechar isso.

Prioridade: **P0** bloqueia uso real ou evento ao vivo, **P1** deve entrar antes de usar com público,
**P2** melhora relevante, **P3** acabamento.

## 2. Cobertura do escopo (`docs/requirements.md`)

Legenda: OK = implementado no código; "mock" = validado só contra o mock; "n/v" = não verificado em execução.

| Requisito | Front | Backend (leitura de código) | Observação |
|---|---|---|---|
| RF01 cadastro e login | OK, mock | Implementado, testes não executados | Sem recuperação de senha nem verificação de e-mail (fora dos RF) |
| RF02.1 a 02.3 CRUD de torneio, exclusão só do criador | OK, mock | Implementado | |
| RF02.4 propriedades e regras do torneio | OK, mock | Implementado | Formato fixo em mata-mata; duração só em minutos inteiros no front |
| RF02.5 e 02.6 co-donos | OK, mock | Implementado, emite evento ao adicionar e remover | |
| RF03 times e integrantes (inclui criação com até 20 integrantes) | OK, mock | Implementado | UI não bloqueia edição de time em partida em andamento (só mostra o 409) |
| RF04 chave, reiniciar, ranking | OK, mock | Implementado | |
| RF05.1 a 05.7 controle das partidas | OK, mock | Implementado | |
| RF06 telões (chave, ranking, round atual, próximas partidas) | OK, mock | n/a | Não validado em tela real nem em TV |
| RN01 a RN12 | OK, mock | Implementado | RN11 e RN08 exigem teste cruzado com o backend (item 5) |
| RNF01 usabilidade em evento ao vivo | **n/v** | n/a | Painel dos donos nunca testado em celular ou tablet |
| RNF02 telões responsivos, alto contraste | Parcial | n/a | Sem tela cheia nem escala para chaves grandes |
| RNF03 tempo real por SSE | OK, mock e cliente SSE | Implementado | Nunca testado contra o stream real nem atrás de proxy |

## 3. Pendências do front

### P0

- **F1. Token expirado derruba páginas públicas e o telão.** `src/lib/api.ts` (linhas 28 a 34) trata qualquer 401, em
  qualquer chamada, apagando o token e redirecionando para `/login`. Um telão aberto numa TV com token vencido
  (a sessão dura 12 h) manda a TV para a tela de login. A leitura pública de torneios públicos deveria continuar
  funcionando. Correção: nas rotas públicas, descartar o token e repetir a chamada como anônimo; redirecionar para o
  login só em rotas protegidas. Confirmar com o backend se um token inválido em endpoint de autenticação opcional
  devolve 401 (item B6).
- **F2. Sessão expira no meio da partida.** O token dura 12 h, não há renovação e o front só descobre quando uma
  ação falha com 401, perdendo o contexto. Para um dono que controla o placar ao vivo isso é grave. Opções: avisar
  antes de expirar (ler o `exp` do JWT), reautenticar sem sair da tela, ou pedir refresh token ao backend (B4).

### P1

- **F3. Falta validar tudo contra o backend real** (roteiro no item 5).
- **F4. Nenhum teste automatizado no front** (0 arquivos de teste). Mínimo recomendado:
  testes unitários de `lib/timer.ts`, `lib/bracket.ts`, `lib/rules.ts` e do `useTournamentLive` (com SSE simulado);
  e um E2E (Playwright) rodando contra o mock com o fluxo criar torneio, cadastrar times, gerar chave, jogar e ver o campeão.
  Os scripts `mock-selftest.mjs` e `sse-client-check.mjs` deveriam virar `npm run test:mock`.
- **F5. Telas nunca validadas visualmente.** Conferir em desktop, tablet e celular, principalmente o painel de
  controle (botões de +/- com tamanho de toque, uma mão só) e os três telões em 1080p e 4K.
- **F6. Imagem de produção do front não funciona com a API.** `brakit-frontend/Dockerfile` serve o build com `serve`
  na porta 3000, sem proxy. O build usa `VITE_API_URL=/api`, então `/api` cai no fallback do SPA e devolve HTML.
  Correção: nginx com `proxy_pass` de `/api` para a API e `proxy_buffering off` (necessário para o SSE), ou
  `VITE_API_URL` absoluto no build mais CORS no backend. O `Dockerfile.dev` e o `docker-compose.yml` usam URL absoluta
  (`http://localhost:8080/api`), diferente do proxy do Vite.
- **F7. Sem CI.** Não existe `.github/` nem pipeline. Criar workflow com `npm ci`, `tsc`, `npm run lint`, `npm run build`
  e os testes do mock.
- **F8. Dependências vulneráveis em produção** (`npm audit --omit=dev`: 3 altas, 1 moderada).
  `react-router-dom` (direta) e `react-router` (correção só em versão major, 7.x); `follow-redirects` (via axios, correção
  sem major); `zod` (direta, e **nem é usada**). Remover o `zod` e atualizar axios resolve parte; o React Router 7 exige
  migração.

### P2

- **F9. Voltar ao destino depois do login.** `LoginPage` e `SignupPage` sempre vão para `/dashboard`, e `ProtectedRoute`
  não guarda a rota pedida.
- **F10. Navegação global.** As páginas de torneio e time não têm cabeçalho com usuário, "Entrar" ou "Sair". Só o
  Dashboard tem.
- **F11. Dashboard.** Sem busca, sem filtro "meus torneios", tamanho de página fixo (12). A ordem vem do backend por
  `id` crescente (`TournamentRepository.getVisiblePage`, `Sort.by("id")`), então torneios novos aparecem na última
  página. Precisa de ordenação decrescente e de filtro no backend (B3).
- **F12. Bloqueios por regra na interface.** Desabilitar editar, renomear e remover integrante quando o time está em
  partida em andamento (RN05), em vez de só mostrar o 409. Os dados das partidas já estão no hook.
- **F13. Diálogos nativos.** 8 usos de `window.confirm`. Trocar por um componente de confirmação acessível e
  adicionar avisos de sucesso (toast). Ações destrutivas hoje não têm confirmação visual consistente.
- **F14. Telões.** Sem botão de tela cheia, sem escala automática para chaves grandes (16 ou mais times rolam na
  horizontal), sem linhas ligando as partidas na chave, ranking sem rolagem automática para muitos times.
  `BracketPreviewPage` e `RankingPreviewPage` não têm breakpoints.
- **F15. SSE com token vencido mostra "torneio indisponível".** Em `lib/events.ts`, 401 e 403 viram `onUnavailable`.
  Diferenciar sessão expirada de torneio removido ou privado.
- **F16. Acessibilidade.** Só 18 usos de `aria-` ou `role=` no projeto; foco depois de ações, contraste e navegação por
  teclado nas abas (componente próprio, não Radix) não foram verificados.
- **F17. Dependências declaradas e nunca importadas** (14): `@hookform/resolvers`, `react-hook-form`, `zod`,
  `class-variance-authority` e os pacotes `@radix-ui/*` (alert-dialog, dialog, dropdown-menu, label, popover, select,
  separator, slot, tabs, tooltip). Os componentes de `src/components/ui` são próprios. Remover ou passar a usar
  (os Radix de dialog e alert-dialog resolveriam F13).
- **F18. Mock e tipos podem divergir do backend.** Considerar gerar os tipos e o cliente a partir do OpenAPI que o
  backend já publica (smallrye-openapi), e rodar os testes de contrato do mock também contra o backend real.

### P3

- **F19. Duração da partida** aceita só minutos inteiros (≥ 1), embora o backend aceite segundos.
- **F20. Acabamento.** Favicon padrão do Vite (`/vite.svg`), mensagens de carregamento sem esqueleto, sem estado
  vazio ilustrado.
- **F21. Repositório.** 2 arquivos de `brakit-frontend/.vite` seguem versionados (`git rm -r --cached brakit-frontend/.vite`,
  o `.gitignore` já foi corrigido).
- **F22. Documentos do front obsoletos.** `GUIDE.md`, `QUICKSTART.md`, `SETUP.md` e `SUMMARY.md` descrevem a versão
  anterior (rotas, serviços e funcionalidades que não existem mais). Atualizar ou apagar; o `README.md` é a referência.
- **F23. Segurança do front.** Token em `localStorage` (exposto a XSS). Aceitável no MVP; mitigar com cabeçalhos
  CSP no deploy e sem HTML dinâmico (hoje não há).

## 4. Pendências do backend

Achados por leitura de código em `brakit-api`. Nada disto foi executado.

- **B1. Documentar como rodar com Java** (a pedido seu, fica com o backend). Hoje: `application-dev.properties`,
  `dev-keys/` e `*.pem` estão no `.gitignore` e não há instrução para criá-los; as chaves JWT só estão configuradas
  para o perfil `%prod`; o banco no dev depende de Dev Services (Docker) ou de um PostgreSQL local; o `README.md` do
  `brakit-api` é o padrão do Quarkus. O `docker-compose.yml` sobe a API com `mvn quarkus:dev` mas sem chaves JWT, então
  não é certo que o login funcione por ele.
- **B2. CORS.** Não há configuração no `application.properties`; só o `docker-compose.yml` o liga por variável de
  ambiente. Definir para produção.
- **B3. Listagem de torneios.** Ordem por `id` crescente e sem busca nem filtro (F11). Sugerido: ordenar do mais novo
  para o mais antigo e aceitar `?q=` e `?mine=true`.
- **B4. Autenticação.** Sem refresh token nem revogação (F2); sem limite de tentativas ou bloqueio no `/auth/login`
  (há só um hash fictício contra enumeração de usuários); sem recuperação de senha nem confirmação de e-mail.
  Confirmar se estão fora do escopo.
- **B5. SSE.** O `TournamentEventBroadcaster` guarda os assinantes em memória: só funciona com uma instância (o próprio
  código comenta isso; alternativa citada: Postgres LISTEN/NOTIFY). Atrás de proxy ou balanceador é preciso desligar o
  buffering e usar timeouts maiores que o keep-alive de 15 s.
- **B6. Confirmar no backend real o que o front e o mock assumem:**
  1. Token inválido ou vencido em endpoint de autenticação opcional (`GET /tournaments`, `/events` etc.): 401 ou trata
     como anônimo? (decide como corrigir F1)
  2. Corpo inválido (JSON quebrado, enum desconhecido) devolve `{ status, message }` ou o erro padrão do Quarkus?
  3. O 404 na reconexão do SSE chega ao cliente `eventsource` com o código HTTP, para o front mostrar "indisponível"?
  4. A ordem dos eventos ao encerrar uma partida: próxima partida, torneio (se o status mudou) e partida encerrada,
     como diz o PDF. Eu só confirmei, no código, que o `MatchControlService` emite os eventos de partida e de
     torneio; a ordem real não foi observada em execução.
  5. Mensagens de erro em português ou inglês? Hoje o front exibe o `message` do backend como veio (inglês).
- **B7. Executar a suíte de testes** (`./mvnw test`) e registrar o resultado. Existem 12 classes de teste cobrindo
  autenticação, co-donos, SSE, chave, controle e cronômetro, ranking, integrantes, times e torneios.
- **B8. Contrato.** Manter o PDF e o `docs/requirements.md` em sincronia com o código e publicar o OpenAPI como
  fonte única (F18).

## 5. Roteiro para fechar a integração (teste manual com backend real)

Executar numa máquina com o backend rodando e o front em `npm run dev`. Marcar cada item.

1. Cadastro, login e `GET /auth/me` (token guardado, reload da página mantém a sessão).
2. Criar torneio com regras diferentes das padrão (por exemplo 2 pontos por vitória, W.O. 5×1, desempate manual, 2 min).
   Conferir que o detalhe do torneio exibe os mesmos valores.
3. Limite de times 1 deve ser recusado (mínimo 2). W.O. com vencedor ≤ perdedor deve dar 400 com mensagem.
4. Cadastrar times (com e sem integrantes), nome duplicado (409), estourar o limite (409).
5. Gerar chave com 2, 3, 5 e 8 times. Conferir byes e a quantidade de partidas.
6. Depois da chave: criar e excluir time (409), mudar limite ou regras (409), mudar nome e visibilidade (ok).
7. Partida: iniciar sem os dois times (409), +/- e valor exato, pausar e retomar o cronômetro, tempo esgotado
   (duração baixa), encerrar. Abrir o telão em outra aba e conferir que acompanha sem recarregar.
8. Empate: modo automático entra em morte súbita e encerra no primeiro ponto; modo manual devolve 409.
9. Vitória manual (RN11: empate vira 1×0; vencedor atrás vira placar de W.O.), desclassificação e desistência.
10. Corrigir resultado: permitido com a próxima partida não iniciada e na final; bloqueado depois; bye não corrige.
11. Campeão: status do torneio `FINISHED`, ranking com campeão em 1º, telão mostrando o campeão.
12. Co-dono: criador adiciona por e-mail; co-dono controla partidas, não exclui o torneio nem gerencia co-donos;
    remover o co-dono encerra o stream dele e a tela mostra torneio indisponível (torneio privado).
13. Torneio privado: anônimo e terceiro recebem 404; telão não carrega.
14. Reiniciar a chave: apaga partidas e desclassificações e volta o status para `SCHEDULED`.
15. SSE: derrubar a API por 30 s e subir de novo; a tela deve voltar a "tempo real" e recarregar chave e ranking.
16. Token vencido (forçar apagando o token ou esperando): comportamento das páginas públicas e do telão (F1).
17. Celular e tablet no painel de controle; TV em 1080p com os três telões por 1 hora seguida.
