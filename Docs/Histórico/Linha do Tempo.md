---
tags: [historico]
atualizado: 2026-10-19
---

# Linha do Tempo

## 2026-09-28

- Projeto nasce com o nome provisório **Wallet**: carteira iOS e Android no estilo
  do [[Pierre]], agregando dados via Open Finance.
- Pesquisa da regulação: [[Open Finance]], [[Caminhos de Acesso]],
  [[Consentimento]], [[Risco Regulatório 2026]], [[Outras Leis]].
- Proposta de [[Stack]] e levantamento de [[Custos]].
- Relatório publicado: https://claude.ai/artifact/DLhB6DUUTeDm7QRxm3HgAR
- Preços dos provedores e revendedores levantados em [[Custos]].
- **Decidido:** desenvolvimento e testes com o Meu Pluggy
  ([[Meu Pluggy no Desenvolvimento]]).
- **Requisito novo:** o Wallet também roda no PC. O Rafael quer abrir no computador,
  entrar com a conta e ver as finanças. Ver [[Stack]].

## 2026-09-29

- **Decidido:** Java 25 + Spring Boot 4.1 e Flutter ([[Java e Flutter]]). Ruby ficou
  de fora.
- Arquitetura desenhada: [[Visão Geral]], [[Core]], [[App Flutter]],
  [[Modelo de Dados]], [[Sincronização]], [[Autenticação]]. [[Fluxo de Conexão]]
  ganhou o fluxo do Meu Pluggy.
- Tarefas T01 a T16 em [[Plano de Implementação]]. Nenhuma linha de código ainda.
- O Rafael perguntou se um serviço basta: basta, e dividir em microsserviços não
  compensa nessa escala (registrado em [[Core]]).
- **Decidido:** um [[BFF]] entre o app e o serviço principal, que passou a se chamar
  [[Core]] e ficou fora da internet. O plano foi para T01 a T18 (T10 e T11 são o BFF).
- Pendências restantes, nenhuma bloqueando o desenvolvimento: [[Decisões Pendentes]].
- Build decidido: **Maven** (não Gradle). O Rafael gerou o core no Initializr; veio como
  War e foi convertido para Jar.
- Repositório no GitHub (`rafaeldossanto/Wallet`); T01, T03 e T04 feitas.
- O Rafael liberou rodar build e testes e tocar sozinho. T05 (identidade) verde.

## 2026-09-30

- T06 (adaptador da Pluggy, fixtures sintéticas do SDK oficial), T07 (conexões), T08
  (sincronização) e T09 (API de leitura), todas verdes e publicadas: 47 testes unitários
  e 53 de integração.
- Mudanças em relação ao desenho: concorrência da sincronização por índice único parcial;
  leitura do provedor fora de transação; `investment_snapshots` para o histórico de
  patrimônio; somas em SQL. Detalhes em [[Sincronização]], [[Modelo de Dados]] e [[Core]].
- BFF e Pluggy real adiados pelo Rafael. Próximos passos dependem dele: T02 (Meu Pluggy),
  T10–T11 (BFF), T12+ (app).

## 2026-10-01

- O Rafael criou o `bff/` no Initializr e liberou o BFF. T10 (porta pública: JWT,
  CORS, limite de requisições, circuit breaker, trace) e T11 (rotas do app), verdes e
  publicadas: 33 testes no BFF.
- O core passou a publicar a chave pública como JWKS; o BFF busca de lá e não tem
  nenhum segredo. `WALLET_JWT_PUBLIC_KEY` saiu do BFF.
- Dois furos achados pelos testes e corrigidos: Bearer vencido barrando o refresh, e
  `kid` fixo deixando o BFF com a chave velha depois de um reinício do core (o `kid`
  virou o thumbprint da chave). Detalhes em [[BFF]] e [[Autenticação]].
- Próximos passos dependem do Rafael: T02 (Meu Pluggy) e T12+ (app).

## 2026-10-02

- O Rafael liberou T12 a T18. O app Flutter ficou pronto para Android, iOS e navegador: 40
  testes, conferido no Chrome e no emulador Android contra o core e o BFF de verdade. Ver
  [[App Flutter]].
- Flutter atualizado de 3.44.2 para 3.47.6 (vale também para o app do Trilha). O Material
  passou a vir do pacote `material_ui`.
- O core ganhou uma **Pluggy de demonstração** no `spring-boot:test-run`: dá para usar o
  app com dados sintéticos sem conta na Pluggy. Ver [[Core]].
- O teste de ponta a ponta achou furos que os testes isolados não pegavam: o BFF
  guardava em cache a home de antes da primeira sincronização; o extrato não recarregava as
  contas; o gráfico de patrimônio desenhava seis meses de zeros. Todos corrigidos e com
  teste. Ver [[BFF]] e [[Plano de Implementação]].
- Próximo passo depende do Rafael: T02 (Meu Pluggy com dados reais). Depois, o backlog.

## 2026-10-03

- Tema preto (pedido de manhã) e, à tarde, redesenho em estilo painel a partir de duas
  referências que o Rafael mandou: **tema claro e escuro**, trilho de botões redondos, blocos
  de indicadores e o **calendário de gastos** na visão geral (dia mais claro quanto mais se
  gastou; sem dia selecionado mostra o mês inteiro, tocar num dia filtra, tocar de novo volta).
  Ver [[App Flutter]].
- Core e BFF ganharam o gasto por dia e a lista de gastos de um período com o banco de cada
  item; o BFF ganhou o histórico dos investimentos por período (1M a TUDO). Ver [[BFF]] e
  [[Core]].
- A Pluggy de demonstração ganhou Nubank, Itaú e XP simulados, para ver o app com cara de uso
  real antes da T02.
- O Rafael pediu e iniciou em sessões separadas (worktrees): o gráfico dos investimentos com
  períodos, o ícone novo do app (a carteira da tela de login, branca no preto e inclinada) e
  o tratamento de desvincular durante uma sincronização.
- Desvincular uma conexão no meio da sincronização deixou de gerar `ERROR` no log: a
  sincronização percebe que a conexão sumiu ao marcar `SYNCING` e antes de gravar, para
  com `INFO` e não grava nada. Dois testes de integração reproduzem as duas corridas. Ver
  [[Sincronização]].
- As três sessões paralelas terminaram e entraram na master. Validação no fim do dia: suítes
  verdes (core 55 unitários + 58 de integração, BFF 41, app 55), ícones conferidos (RGB sem
  transparência) e a tela de investimentos testada no navegador contra a demo, com 400 dias
  de histórico inseridos no banco descartável: a variação de cada período bateu com as somas
  no banco. A dica de IDs de demonstração do app passou a citar Nubank, Itaú e XP.
- Pedidos do Rafael no fim do dia: na tela de investimentos, os tipos à esquerda e os gráficos à
  direita (evolução em cima, distribuição embaixo); roscas finas com pontas arredondadas e
  clicáveis (a fatia mostra a porcentagem e o valor no centro), também nos gastos por categoria;
  e os **logos reais dos bancos** no lugar das iniciais (o SVG que a Pluggy serve, com as
  classes CSS passadas para os elementos, porque o `flutter_svg` não lê `<style>`). Ver
  [[App Flutter]].
- CI no GitHub Actions: um workflow por parte (core, BFF, app), cada um rodando só quando a
  pasta dele muda. A primeira execução passou nos três (core em 1min36s, com Postgres no Docker
  do runner; BFF em 53s; app em 2min05s). Ver o README.

## 2026-10-04

- App de Windows instalável (T19), pedido do Rafael: mesmo projeto Flutter, sem outra
  linguagem. Sessão como no celular (`X-Wallet-Client: desktop`, que o BFF passou a aceitar),
  Windows Hello no lugar da digital, janela de instância única e instalador Inno Setup gerado
  pelo workflow Desktop no GitHub. Ver [[App Flutter]].

## 2026-10-05

- App de Windows como o Discord, pedido do Rafael: o X esconde na bandeja, "Abrir com o Windows"
  (começa na bandeja) e atualização automática pelos Releases do GitHub, com o instalador
  conferido por SHA-256 antes de rodar; na bandeja instala sozinho, com a janela aberta avisa.
  A janela passou para o `window_manager` em Dart; a casca C++ ficou só com a instância única.
  Primeira versão publicada nos Releases: v0.1.0. Ver [[App Flutter]].
- À tarde, a pedido do Rafael: visual de vidro como o do macOS (cantos arredondados, os três
  botões coloridos à esquerda e fundo translúcido desfocado, com opção de fundo sólido nos
  Ajustes) e o aviso de versão nova no canto, como o do Claude Desktop, cujo botão já instala.
  Achado nos testes: a seção Computador procurava o provider sem o "?" e quebraria os Ajustes no
  app instalado. Publicada a v0.1.1, que a 0.1.0 instalada baixa sozinha.
- O atualizador passou a ler o `latest.json` publicado em cada Release, pelo link de download, em
  vez da API do GitHub (60 consultas por hora por conexão, que estouraram acompanhando builds), e
  a tentar de novo em 30 min depois de uma falha. Saiu na v0.1.2.

## 2026-10-12

- Ícone novo, escolhido pelo Rafael entre seis opções: cartões empilhados (verde-limão, azul e
  branco sobre o preto). Aplicado em todos os ícones (Windows, bandeja, favicon, web, Android,
  iOS) e publicado na v0.1.3. Ele não conseguiu terminar a conexão dos bancos no Meu Pluggy; a
  T02 segue pendente.

## 2026-10-18

- iPhone sem a conta paga da Apple: o workflow iOS gera um `.ipa` sem assinatura, que o AltStore
  assina com um Apple ID gratuito (7 dias, renovação automática), e uma fonte do AltStore para
  instalar e atualizar pelo celular. A tela de login ganhou o endereço do servidor, para o
  celular falar com o BFF no PC pela Wi-Fi. O tablet Android ganha um APK numa sessão paralela.
- Branches: a `master` virou `main` (produção, de onde saem as versões) e há a `dev` (trabalho).
  Os workflows recusam tag de versão fora da `main`.
- Tablet Android: o workflow Android gera um APK a cada mudança no `app/` e o anexa aos Releases
  numa tag. Ganhou uma chave de assinatura própria, fora do git, para as versões novas instalarem
  por cima sem perder os dados, e o app passou a aceitar HTTP para falar com o BFF no PC pela
  Wi-Fi até o deploy com HTTPS. Faltam os quatro segredos `ANDROID_*` no GitHub, que o Rafael
  cria. Ver [[App Flutter]].
- Auditoria das chamadas à Pluggy, pedido do Rafael depois de discutir a segurança da
  integração. Em vez de um serviço gateway à parte, decidido contra (o módulo `provider` já
  isola a Pluggy; o deploy terá restrição de saída, webhook entrando pelo BFF e cofre de
  segredos), cada requisição do core à Pluggy vira uma linha em `provider_calls` e uma linha de
  log `chave=valor`: quando, quem, qual conexão, qual operação, por quê, status e duração, sem
  nenhum dado financeiro ou credencial. Guardada por 180 dias. Ver [[Core]].
- "Conectar banco" no Android com o widget Pluggy Connect, pedido do Rafael para cair direto no
  app do banco onde ele já está logado. O core cria o connect token (com o id do usuário e o deep
  link de volta), o BFF repassa, e o app abre o widget numa WebView; a autorização do Open Finance
  vai para o app do banco e volta por `com.wallet.wallet://pluggy-connect`. O vínculo pelo Item ID
  continua para o Meu Pluggy, a demo, o iOS, o PC e o navegador. Para testar no trial, que acaba
  por volta de 2026-10-21. Ver [[Fluxo de Conexão]].
- O tablet Android passou a se atualizar pelo próprio app, como o Windows, pedido do Rafael para
  as versões novas chegarem com um toque, sem entrar no GitHub. O workflow Android publica um
  `latest-android.json` junto do APK; o app o lê pelo link de download (nunca pela API), baixa o
  APK em segundo plano para a pasta privada e confere o SHA-256. Nada instala sozinho: o aviso do
  canto oferece Atualizar, que entrega o APK ao instalador do Android pela API de sessão do
  `PackageInstaller`; na primeira vez o app explica e abre a permissão "Instalar apps
  desconhecidos". O atualizador saiu de `core/desktop` para `core/updates`, dividido pelos dois.
  Vale a partir da 0.1.4, que ainda se instala à mão. Ver [[App Flutter]].
- Containers com nome claro, pedido do Rafael para entender o que está rodando no Docker: em vez
  dos nomes aleatórios, o Postgres do core aparece como `wallet-core-demo-db-xxxx` (demo),
  `wallet-core-pluggy-db-xxxx` (Pluggy de verdade) ou `wallet-core-test-db-xxxx` (testes). Ver [[Core]].
- Planejamento do mês, pedido do Rafael depois de fazer à mão, com o holerite e as faturas, a
  conta de quanto sobra do salário: salário líquido − faturas − gastos fixos. O salário vem do
  extrato (previsto pelo mês anterior até cair, ou o valor que ele definir), cada cartão mostra a
  fatura que vence no mês com as compras e parcelas (o total é o do banco; a diferença aparece
  como outros lançamentos), e os gastos fixos fora do cartão (mensalidade, aluguel, boletos) são
  cadastrados uma vez. Nova aba Planejamento e um cartão "Sobra do mês" na visão geral. Ver
  [[Core]] e [[App Flutter]].
- Gastos fixos sugeridos pelo extrato, o passo combinado para depois do cadastro à mão: os débitos
  de conta que se repetem todo mês (condomínio, luz, água, internet, plano de saúde, aluguel)
  aparecem no cartão de gastos fixos, com um toque para adicionar (formulário preenchido) e um
  para dispensar de vez. Sem pagamento de fatura, sem o que já é gasto fixo e sem o que parou de
  sair. Ver [[Core#Gastos fixos sugeridos pelo extrato (desde 2026-10-18)]].

## 2026-10-19

- A `dev` foi para a `main` em três PRs do Rafael: #1 (Android, auditoria da Pluggy, planejamento
  do mês), #2 (segurança e LGPD) e #3 (excluir conta pelo app). Antes do #1, a revisão corrigiu
  quatro pontos: o duplo toque no planejamento dava 500; falhas por exceção não verificada não
  eram auditadas; uma atualização pronta se perdia na checagem seguinte; e as respostas da
  instalação no Android não ficavam presas à sessão certa.
- Auditoria de segurança e LGPD (achados A1, A2, A3, A19 e L1):
  - Chave de gateway entre BFF e core (`X-Gateway-Key`, `WALLET_GATEWAY_KEY`). O core recusa com
    403 tudo o que chega sem ela, menos o health. Com `SPRING_PROFILES_ACTIVE=prod`, a subida
    falha sem uma chave forte. O core escuta no loopback por padrão.
  - O rate limit conta o IP real da conexão e só aceita `X-Forwarded-For` vindo de
    `WALLET_TRUSTED_PROXIES`.
  - Teto de 256 KB no corpo das requisições (413).
  - Exclusão da conta (`DELETE /api/me`, LGPD art. 18, VI), pedindo a senha de novo. Revoga cada
    banco na Pluggy e apaga o usuário e tudo dele em cascata. `provider_calls` fica 180 dias como
    prova da revogação.
  - O `.env.example` na raiz lista todas as variáveis. Ver [[Autenticação]] e [[BFF]].
- Excluir conta pelo app, em Ajustes → Zona de perigo. O usuário confirma, digita a senha de novo
  e a tela fica travada enquanto o core revoga os bancos (até 2 min). A conta bloqueada por senha
  errada agora diz até quando (`lockedUntil` no 423). Fica em aberto: o access token ainda vale
  até 15 min depois da exclusão. Ver [[App Flutter]].
- **v0.1.4** publicada nos Releases, a pedido do Rafael, com a tag anotada no merge do PR #3
  (`99b3e3d`). É a primeira versão com tudo de 2026-10-18 e 2026-10-19: o app Android (APK que se
  atualiza pelo próprio app e "Conectar banco" pelo Pluggy Connect), o planejamento do mês com os
  gastos fixos sugeridos, a auditoria das chamadas à Pluggy, as correções de segurança e a
  exclusão de conta. Seis arquivos: o instalador de Windows com o `latest.json`, o APK com o
  `latest-android.json` e o `.ipa` com o `altstore.json`.
  - **O APK saiu com a chave de debug**, porque os quatro segredos `ANDROID_*` ainda não existem no
    repositório. Um APK assinado depois com a chave própria só instala por cima dele depois de
    desinstalar. Quando o Rafael criar os segredos, o workflow Android da tag roda de novo e
    troca o APK e o manifesto (o envio usa `--clobber`). Até lá, esse APK não vai para o tablet.
  - O Windows e o iPhone não têm essa pendência: o instalador não depende dela, e o `.ipa` é
    assinado pelo AltStore na instalação.
- Cofre de memória do projeto, fora do repositório, em `E:\WalletMemory`: tudo deste cofre com
  mais detalhe de código, as auditorias A1 a A21 e L1 a L19 com a situação de cada achado, as
  decisões numeradas e o histórico de commits. Serve para retomar o contexto entre sessões do
  Claude.

## 2026-10-21

- Nada é criado sozinho fora do banco de dados, pedido do Rafael antes do deploy no EC2, para
  nenhum container ficar esquecido nem um erro de criação passar despercebido e gerar custo. O
  `test-run` deixou de criar um Postgres no Docker e usa o banco local, o mesmo do
  `spring-boot:run`, onde os dados ficam salvos. Só os testes de integração ainda criam container,
  e eles somem sozinhos. Com `SPRING_PROFILES_ACTIVE=prod`, o core não sobe sem as chaves do JWT
  e de criptografia, em vez de inventar uma chave temporária, como já acontecia com a chave de
  gateway. As tabelas continuam sendo criadas pelo Flyway. Ver [[Core]].
- O Rafael pediu para fechar todas as pendências técnicas das auditorias antes da landing page de
  venda. O trabalho foi dividido em sessões paralelas a partir da `dev`, e a primeira a terminar
  fechou os achados de conexão e de Pluggy (A6, A7, A8, A9, A17 e A20):
  - em produção, o core não sobe no modo `MEU_PLUGGY`, que desliga a checagem de dono do item;
  - um item de outra pessoa responde igual a um item que não existe, sem revelar que ele já está
    vinculado;
  - cada usuário pode ter até 10 conexões, e vínculos em paralelo do mesmo usuário passam um de
    cada vez;
  - o "Atualizar" conta o intervalo a partir da última tentativa, qualquer que tenha sido o
    resultado, inclusive a primeira sincronização;
  - o BFF limita vincular banco e pedir o token do Pluggy Connect a 10 por hora por usuário;
  - o log da Pluggy registra só o status e o código, nunca a mensagem.

  Ver [[Fluxo de Conexão]] e [[Sincronização]].

## 2026-10-22

- As outras duas sessões da rodada de pendências técnicas terminaram.
- **Um usuário pesado não derruba mais os outros** (A10, A11, A12, A13 e A18):
  - a busca do extrato vale para até 93 dias, decifra no máximo 5000 linhas e tem limite de
    buscas ao mesmo tempo e por minuto;
  - o pool do banco é explícito, e pool cheio responde 503 `service.busy` em poucos segundos;
  - as rotas caras têm vagas próprias (busca, telas compostas e "Atualizar");
  - o BFF tem um circuito por grupo de rotas, então a Pluggy fora do ar não derruba o resto do
    app;
  - o histórico de patrimônio lê só o período pedido;
  - o `month` inválido para no BFF;
  - a saúde pública virou `/livez`, que não toca no banco, e os detalhes ficam numa porta de
    gestão só no `127.0.0.1`.

  Ver [[Core]] e [[BFF]].
- **Conta e login** (A4, A5, A14, A16, L1-c, L11, segundo fator e logo novo):
  - **e-mail:** módulo `mail` no core, por SMTP de qualquer provedor, e só no log fora de
    produção;
  - **cadastro e entrada:** o cadastro responde igual para qualquer e-mail e só entra quem
    confirma pelo link. O bloqueio conta por e-mail + IP, dobra a cada vez e avisa o dono, e
    um limite global protege o BCrypt;
  - **Ajustes:** nome e e-mail podem ser trocados (o e-mail com confirmação), e há segundo fator
    TOTP com códigos de recuperação;
  - **token:** tem `aud`, e o de uma conta excluída responde 401 limpo, não 500;
  - **logo:** login, cadastro e trilho usam os cartões empilhados.

  Migration V10. Ver [[Autenticação]].
- **Code review do PR #4** achou dois defeitos, corrigidos com teste que reproduz:
  - a limpeza noturna (`AccountHousekeeping`) não rodava pelo agendador: o `@Transactional` era
    ignorado porque o agendador chama o próprio objeto, não o proxy. Contas não confirmadas, links
    vencidos e contadores de bloqueio nunca eram apagados. Agora a transação é aberta dentro do
    método (`AccountHousekeepingIT` roda a tarefa como o agendador roda);
  - vincular banco chamava a Pluggy dentro da transação, com o lock por usuário: dez vínculos em
    paralelo com a Pluggy lenta ocupavam o pool inteiro e os outros usuários levavam 503. A Pluggy
    saiu da transação, e o lock ficou só na transação curta que conta e grava
    (`ConnectionSlowProviderIT`). Ver [[Fluxo de Conexão]];
  - desvincular tinha o mesmo defeito (a revogação na Pluggy dentro da transação). A Pluggy saiu
    da transação, e a linha só é apagada depois que a revogação deu certo, numa transação curta
    (`ConnectionSlowProviderIT` e, para a revogação que falha, `PluggyConnectModeIT`).

## 2026-10-23 e 2026-10-24

- O Rafael pediu para tocar durante a noite tudo o que não dependia dele. Foi o primeiro lote no
  modelo novo: o chat principal decide e especifica, e sessões no Sonnet executam.
- **Lista de espera** (módulo `waitlist`, V11):
  - inscrição com confirmação por e-mail;
  - descadastro em um clique (RFC 8058);
  - páginas de confirmar e de sair no BFF;
  - comunicado de abertura por um comando no servidor.

  Ver [[Core]] e [[BFF]].
- **Landing page** em `site/`, com o visual do app e o formulário da lista de espera. Ver
  [[Landing Page]].
- **Senha** (V12): "Esqueci minha senha", "Trocar senha" e códigos de recuperação novos. Um
  token emitido antes da troca deixa de valer (V13). Ver [[Autenticação]].
- **Deploy preparado:** `deploy/` com compose, HTTPS automático, redes separadas e backup. Testado
  localmente; nada foi criado na AWS. Ver [[Deploy]].
- **Rascunhos legais** em `Docs/Legal/`: política, termos, ROPA, RIPD, incidentes e canal do
  titular, além das páginas do site. São versões preliminares, para revisão jurídica.
- **Consentimento** (V13):
  - tela de finalidade antes de conectar;
  - registro de cada consentimento e revogação;
  - consentimento vencido parando a sincronização, com aviso e "Renovar" no Android.

  Ver [[Fluxo de Conexão]].
- **"Baixar meus dados"** (módulo `privacy`): exportação completa em JSON. Também os logs sem IP
  nem mensagem de erro.
- **Retenção técnica:** limpeza noturna de transações removidas há mais de 90 dias, de
  sincronizações antigas e de sessões vencidas.
- **Nome dos gastos fixos cifrado** (V15) e **registros de acesso** de 6 meses do Marco Civil
  (V14), com o IP cifrado.
- **Webhooks da Pluggy** (V16), tratados como dica de sincronização, atrás de um segredo
  (fecha o A21). O registro é feito por um comando.
- **Aceite versionado dos termos** (V17): caixa no cadastro e aviso para quem tem versão antiga.
- Com isso, a auditoria de segurança de 2026-10-19 fica sem achado aberto.
- A revisão de código do PR #5 encontrou três bloqueadores, corrigidos na `dev`:
  - **"Esqueci minha senha" não abria em produção:** o Caddy não repassava `/password/*` ao BFF, e
    a página caía no app. Agora o `CaddyRoutesTest` do BFF confere que toda página pública do
    BFF está no Caddyfile. Ver [[Deploy]].
  - Os dois `ExceptionLog` passaram a usar `nonNull`.
  - O registro de acesso passou a ser montado no `AccessRecordMapper`, seguindo as convenções da
    casa.

## 2026-12-01

- O Rafael ligou o Meu Pluggy aos bancos de verdade. Antes de rodar com dados reais, a integração
  foi conferida contra o SDK oficial da Pluggy (`pluggy-node`): login, item e seus 7 status,
  contas, `/v2/transactions` com cursor, faturas e investimentos batem com o que o Wallet lê.
  Seguem abertos para a T02, com dados reais: o sinal do valor no cartão, o `clientUserId` dos
  itens do Meu Pluggy e se o Meu Pluggy entrega um item por banco ou um só.
- **Produto recusado não derruba a sincronização:** um 403 numa chamada de dados virou
  `provider.forbidden`. Faturas e investimentos recusados são pulados, sem apagar nem fechar o
  que já estava gravado. Ver [[Sincronização]].
- O tempo limite da Pluggy ficou configurável (`WALLET_PLUGGY_TIMEOUT`, padrão 10 s), sem
  aumentar o padrão: a exclusão de conta está calibrada nele.
- **Calendário de gastos translúcido e menor**, a pedido do Rafael, depois de ver os prints da
  interface: o fundo azul sólido virou um véu de azul com borda fina, e a grade passou a ocupar a
  largura do cartão com semanas baixas (36 px), sem sobra vazia nas laterais. Ver [[App Flutter]].
- O bloco "Faturas de cartão" da visão geral passou do rosa dos gráficos para vermelho, uma cor
  própria do tema (`WalletColors.debt`), a pedido do Rafael. As faturas na barra do salário (sobra
  do mês, na visão geral e no Planejamento) seguem o mesmo vermelho, em tons, para dois cartões
  não se confundirem.
- O resumo "Sobra do mês" do Planejamento também saiu do azul cheio, a pedido do Rafael: véu
  cinza translúcido no tema escuro e véu claro no claro, com borda fina. Nenhum cartão usa mais o
  azul sólido; o `onFeature` saiu do tema.
- O Rafael conectou pelo Open Finance o banco onde recebe o salário. O Planejamento passa a ler o
  líquido exato do mês pela categoria Salário da Pluggy; se ela não marcar o depósito como salário,
  o plano é um "Marcar como salário" que aprende a origem.
- **v0.1.6** (build 7) lançada, a pedido do Rafael: leva tudo desde a v0.1.4, já que a 0.1.5 subiu
  a versão mas nunca ganhou tag. O APK ainda sai com a chave de debug: os segredos de assinatura
  do Android continuam faltando no GitHub.

## 2026-12-02

- **Modo pessoal** (padrão fora de produção): o Wallet abre direto, sem cadastro nem login, como o
  dono da única conta. O BFF só atende o próprio PC e a rede local (`network.not_local`), recusa
  host que seja nome (`network.host_not_allowed`, contra DNS rebinding) e desliga cadastro, login
  por senha, links de e-mail, lista de espera e webhook. Em `prod` o modo não sobe. Detalhes em
  [[Autenticação]].
- Repositório público: nomes reais saíram das fixtures e dos padrões; o nome do dono vem de
  `WALLET_OWNER_NAME`, no ambiente de quem roda.
- **v0.1.7** (build 8) lançada com o modo pessoal. O pareamento do tablet fica para a próxima.
- Contas reais pelo MeuPluggy: duas das três conexões falhavam na primeira sincronização porque o
  vencimento do cartão vinha como data pura (`2026-12-10`) e o core só lia timestamp. Toda data da
  Pluggy agora aceita data pura como o próprio dia (`@PluggyDate`).
- Conexões do MeuPluggy mostram o banco real (nome e logo da Pluggy), descoberto pelo código COMPE
  das contas; a regra fica em `MeuPluggyInstitutions`, e a sincronização mantém o nome atualizado
  mesmo quando não há dado novo.
- Testes do core sobem um Postgres só (de 9 min e 15 containers para menos de 3 min e 1).
- **v0.1.8** (build 9) lançada com essas correções.
- **O app de Windows sobe o core e o BFF sozinho**, a pedido do Rafael, que não queria subir os
  servidores à mão nem deixar nada iniciando com o Windows. O instalador passa a levar os jars e um
  Java 25 do `jlink`; o app inicia os dois ao abrir ("Iniciando o Wallet…") e encerra ao sair, com
  um job object para o caso de travar. O workflow Desktop testa o Java embutido subindo o BFF. Ver
  [[App Flutter]].
- Depois de ver os prints, o Rafael pediu a legenda com bolinhas na "Sobra do mês" da visão geral
  (a mesma do Planejamento) e a barra de limite dos cartões só em azul, sobre cinza, com o "% usado"
  em cima. Entraram antes da tag.
- **v0.1.9** (build 10) preparada com isso, a pedido do Rafael; a tag é ele quem cria.
- O Rafael quer abrir o Wallet no iPhone fora de casa, sem depender do PC: o caminho é o servidor na
  AWS, que ele sobe. Preparado o **servidor só do dono** (`WALLET_OWNER_ONLY`): cadastro fechado,
  Meu Pluggy aceito e SMTP opcional em produção, e um comando que dá ao dono o e-mail e a senha
  (a conta do modo pessoal não tem nenhum dos dois). O app aceita o endereço do servidor digitado só
  pelo nome (vira `https://`) e, apontado para ele, o app de Windows não sobe os servidores locais.
  Passo a passo, com a cópia do banco do PC, em [[Deploy]].
- O Rafael não quer um domínio nem o Wallet exposto na internet: o servidor da AWS fica **privado, pelo
  Tailscale**. O `deploy/compose.private.yaml` tira o Caddy e deixa o BFF só em `127.0.0.1:8080`; o
  Tailscale serve o HTTPS no nome da máquina na rede dele (`wallet.<rede>.ts.net`). Nenhuma porta de
  entrada fica aberta (nem a 22: o SSH também passa pelo Tailscale), e o iPhone usa o app do Tailscale
  ligado. Passo a passo em [[Deploy]].
- **v0.1.9** (build 10) publicada a pedido do Rafael, com Windows, Android e iOS. O primeiro build do
  APK falhou por um 429 do Maven Central (limite de requisições, transitório) e passou ao rodar de novo.
- **Assinaturas nos cartões**, a pedido do Rafael, que queria ver com destaque o que é cobrado todo mês
  e em qual cartão. As mensais são detectadas sozinhas nas compras do cartão: a mesma descrição no mesmo
  cartão, em pelo menos 2 dos últimos 6 meses, com as regras de série dos débitos recorrentes (agora em
  `RecurringSeries`). Parceladas e linhas de IOF ficam fora, e assinatura cancelada some quando a
  cobrança do mês não vem. "Não é assinatura" oculta uma mensal, e dá para desfazer. Como o Open Finance
  só guarda 12 meses, uma cobrança anual não se detecta: o Rafael escolheu marcar à mão no Extrato. A
  marcação guarda uma cópia da compra, que sobrevive à retenção, e o app mostra a próxima renovação
  (V18). A aba Cartões passou a usar a largura toda, como o Início: os cartões ficam à esquerda e o
  painel de Assinaturas à direita (no celular, em cima). O Início ganhou um resumo com o total por mês.
  Ver [[Core]], [[BFF]] e [[App Flutter]].
- **v0.1.10** (build 11) preparada com as assinaturas, a pedido do Rafael.
- **Ordem dos cartões**, a pedido do Rafael: na aba Cartões, cada cartão tem uma alça para arrastar
  (no celular, basta segurar o cartão). A ordem fica salva no servidor (`card_positions`, V19), então
  vale em todo aparelho ligado ao mesmo Wallet. O Início e os grupos do painel de Assinaturas seguem a
  mesma ordem.
- Depois de ver as assinaturas, o Rafael notou uma mensal que tinha virado plano anual e continuava na
  lista. Agora, quando o mesmo cartão recebe uma cobrança com a mesma descrição, depois da última
  mensal e com mais que o dobro do valor dela, a mensal sai da lista na hora, sem esperar a cobrança
  do mês seguinte atrasar.
- **v0.1.10** publicada e **v0.1.11** (build 12) preparada com a ordem dos cartões, a pedido do Rafael.
