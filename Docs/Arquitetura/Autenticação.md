---
tags: [arquitetura, seguranca, auth]
atualizado: 2026-12-01
---

# Autenticação

Conta própria do Wallet (e-mail e senha, e um segundo fator opcional). A mesma conta entra no
celular, no Windows e no navegador. O [[Core]] cuida de senha, bloqueio, e-mails da conta e
tokens; o [[BFF]] decide como entregar os tokens a cada plataforma e serve a página que os links
dos e-mails abrem.

## Quem faz o quê

| | Core | BFF |
|---|---|---|
| Senha, bloqueio, tokens, 2FA | Guarda o hash, conta tentativas, emite e rotaciona, confere o código | Repassa e diz ao core de onde veio o pedido (`X-Wallet-Client-Address`) |
| E-mails da conta | Monta e manda (módulo `mail`, SMTP) | Serve a página `/email/confirm` |
| Assinatura do JWT | Tem a **chave privada** RS256 e publica a pública no JWKS | Busca a **chave pública** no JWKS do core |
| Cookie, CORS, CSRF | Não sabe que existem | Cuida de tudo |

## Cadastro com confirmação por e-mail (achado A16, desde 2026-10-22)

O pedido leva `acceptTerms: true` (L15, abaixo); sem isso, 400 `validation.failed`, o único desvio da resposta neutra.

O cadastro responde **sempre igual**: `202` sem corpo ("enviamos um link para seu e-mail"). O
que acontece por trás depende do e-mail, e só o dono descobre, na caixa de entrada:

| O e-mail... | O core faz |
|---|---|
| é novo | Cria a conta **não confirmada** e manda o link de confirmação |
| já tem conta confirmada | Manda um aviso ao dono ("alguém tentou criar uma conta com este e-mail"), no máximo 1 por hora. A senha digitada não vai para lugar nenhum |
| tem conta **não** confirmada | O cadastro mais recente vence, com a senha dele, e vai um link novo (os anteriores param de valer) |

Por que o mais recente vence: manter o primeiro deixaria alguém se cadastrar antes com o e-mail
de outra pessoa e esperar o dono confirmar uma conta com a senha do estranho dentro.

- **Ninguém entra antes de confirmar.** No login, conta não confirmada responde
  `401 auth.invalid_credentials`, **igual a senha errada**, e conta como falha no bloqueio:
  outra resposta deixaria um estranho que cadastrou o e-mail da vítima descobrir se ela já tinha
  conta. Com a senha certa, o core reenvia o link (dentro do limite). O app diz, na mensagem de
  senha errada, "se você acabou de criar a conta, abra antes o link que enviamos".
- **O link:** `<WALLET_PUBLIC_URL>/email/confirm#token=...`, uma **página do BFF** (e não uma rota
  do app web): funciona em qualquer lugar onde o e-mail for lido, inclusive num celular que só
  tem o app Android, e não depende de o app web estar publicado. O token vai depois do `#`, que o
  navegador nunca envia: não aparece em log de acesso do BFF nem de proxy. A página só confirma
  quando a pessoa toca no botão (POST `/api/auth/email/confirm`), então leitores de e-mail que
  abrem todo link sozinhos não confirmam nada. Página com CSP restrita e `Referrer-Policy: no-referrer`.
- **O token:** 256 bits aleatórios, guardado como SHA-256 (como o refresh), vale **24 h**, uma vez
  só, e só o mais novo de cada finalidade. No máximo **3 links por hora** por conta (o do cadastro
  conta). `POST /api/auth/email/resend` pede outro, com a mesma resposta `202` para qualquer e-mail.
- Conta nunca confirmada é apagada depois de **7 dias** (limpeza noturna, `AccountHousekeeping`).
  A migration V10 marcou as contas que já existiam como confirmadas.

> [!note] O risco que sobrava foi fechado (desde 2026-10-23)
> Se alguém cadastrar o e-mail da vítima depois dela e a vítima abrir justamente esse segundo link,
> a conta nasce com a senha do estranho. A vítima não consegue entrar (percebe na hora) e a conta
> está vazia. Agora ela retoma a conta com "Esqueci minha senha" ([[#Esqueci minha senha e trocar a senha (desde 2026-10-23)]]).

## Esqueci minha senha e trocar a senha (desde 2026-10-23)

**Esqueci minha senha** (tela de entrada → "Esqueci minha senha" → e-mail):

1. `POST /api/auth/password/forgot` `{email}` → **202 sem corpo para qualquer e-mail**. O core só age
   se a conta existe **e está confirmada** (a não confirmada tem a porta do cadastro; a inexistente
   não ganha nada): grava um token em `email_tokens` com a finalidade `PASSWORD_RESET` (V12),
   SHA-256, **1 h** de validade (`wallet.auth.email-links.password-reset-ttl`), só o mais novo vale,
   no máximo **3 por hora** por conta, e manda o link `<WALLET_PUBLIC_URL>/password/reset#token=...`.
2. A página do BFF (`/password/reset`, mesmo desenho da de confirmação; token depois do `#`) pede
   "Nova senha" e "Repita a nova senha" (8 caracteres ou mais, iguais) e só age no botão "Trocar
   senha": `POST /api/auth/password/reset` `{token, newPassword}` → **204**. Link desconhecido,
   vencido, usado, trocado por outro ou de outra finalidade (o do cadastro não troca senha, e o de
   senha não confirma conta): **422 `auth.link_invalid`** (o mesmo status e código da confirmação de e-mail), e o
   link de outra finalidade não é gasto.
3. Efeitos, na mesma transação: novo hash BCrypt; token gasto; **todas as famílias de refresh
   revogadas** e `users.password_changed_at` gravado (todas as sessões caem, e os access tokens já
   emitidos também: ver abaixo); zerados os
   contadores de falha do e-mail (o do e-mail inteiro e o do endereço de onde a página chamou); e
   um aviso ao dono, "Sua senha do Wallet foi trocada", **sem link** e sem endereço de contato
   ("se não foi você, troque a senha de novo pelo 'Esqueci minha senha'"). O **2FA continua
   ligado**: o login segue pedindo o código, porque um link na caixa de entrada não é um app autenticador.

**Trocar senha** (logado): `PUT /api/me/password` `{currentPassword, newPassword}` → **204**. A senha
atual passa pelo `PasswordConfirmation`: errada é **403 `auth.wrong_password`** e conta para o
bloqueio, como na exclusão da conta. Nova igual à atual: **400 `validation.failed`**. Mesmos efeitos
do reset (revoga todas as famílias, **a atual também**; aviso ao dono); o app apaga a sessão local
e abre a entrada com "Senha trocada. Entre de novo com a senha nova."

**Códigos de recuperação novos:** `POST /api/me/two-factor/recovery-codes` `{password, code}` → **200**
com 10 códigos que **trocam os antigos**, mostrados só ali. 2FA desligado: 409 `two_factor.not_enabled`;
senha errada: 403 `auth.wrong_password`; código errado: 403 `auth.invalid_two_factor_code` (403
porque há sessão aberta, e conta para o bloqueio, como ao desligar).

**Access token emitido antes da troca (desde 2026-10-23):** um JWT não se revoga, então a V13 criou
`users.password_changed_at`, gravado no reset e na troca. O `ActiveUserInterceptor` (a mesma consulta
por chave primária que já confere se o usuário existe) recusa com **401 `auth.unauthenticated`** o token
cujo `iat` é anterior a essa data, e o app já sabe lidar com ele: renova (o refresh foi revogado, então
falha) e mostra a entrada. O `iat` tem precisão de segundo, então a troca vale a partir do começo do
próprio segundo: entrar de novo no mesmo segundo da troca funciona; um token emitido nesse mesmo segundo
antes da troca passa (o refresh dele já caiu).

No BFF essas duas rotas de sessão contam como as que pedem a senha de novo (por usuário, com o limite
do login), e as de `/api/auth/password/*` como o resto de `/api/auth/**` (por IP).

## Tokens

| Token | Vida | Onde fica no celular | Onde fica no navegador |
|---|---|---|---|
| Access (JWT RS256, `aud` = `wallet-api`) | 15 min | Memória | Memória |
| Refresh (opaco) | 30 dias | `flutter_secure_storage` (Keychain/Keystore) | Cookie `HttpOnly`, `Secure`, `SameSite=Strict`, só em `/api/auth` |

- O app diz quem é pelo header `X-Wallet-Client: mobile`, `desktop` ou `web`, e o BFF
  escolhe a entrega. No `web`, o refresh vai só no cookie e **nunca** no corpo; no `mobile`
  e no `desktop`, vai no corpo e o app guarda no cofre do sistema.
- O BFF valida o JWT com a chave pública e repassa o mesmo Bearer ao core, que valida
  de novo. A chave vem de `/internal/.well-known/jwks.json`; o `kid` é o thumbprint da
  chave, então uma chave nova no core é buscada pelo BFF sem reiniciar nada.
- **Audience (achado A14, desde 2026-10-22):** todo access token leva `aud: "wallet-api"`, e o BFF
  e o core exigem esse valor. Ele diz "sessão de um usuário na API do Wallet" (as duas pontas: o
  BFF repassa o mesmo token). Qualquer outra coisa que a mesma chave venha a assinar (um link de
  vida curta, um token de serviço) leva outra audience e não passa por sessão. Token sem `aud`
  (emitido antes) vira **401**; o app renova com o refresh, que é opaco e não muda, e ninguém é
  deslogado.
- **Usuário que não existe mais (achado L1-c, desde 2026-10-22):** JWT não se revoga, então depois
  de excluir a conta o access token ainda passaria por até 15 min. O core confere em toda
  requisição que o `sub` do token ainda existe (`ActiveUserInterceptor`, uma busca por chave
  primária) e responde `401 auth.unauthenticated` se não, em qualquer rota, inclusive uma segunda
  exclusão (o app conta esse fim como "Sua conta foi excluída"). É um interceptor do MVC e não um
  passo da cadeia de segurança para que pool cheio vire o mesmo `503 service.busy` do resto. Antes, uma escrita nessa janela (gasto
  fixo, salário) batia na FK do usuário apagado e virava 500.
- As rotas `/api/auth/**` **ignoram o Bearer**: o app pede refresh justamente com o
  access token vencido, e esse header não pode atrapalhar.
- No `web`, um refresh recusado pelo core (vencido, revogado ou reusado) também
  **apaga o cookie**, e o logout sempre apaga.
- **Rotação com detecção de reuso (no core):** cada refresh gera um novo e aposenta o
  anterior. Reusar um refresh aposentado revoga a família inteira. Tolerância de 1 min
  para o aparelho que perdeu a resposta.
- No app, a renovação é **uma por vez** (single-flight).

## Login, passo a passo (no core)

1. E-mail normalizado (minúsculo, sem espaços).
2. **Bloqueado?** Responde `423 auth.locked` com `lockedUntil` **antes de qualquer hash**.
3. **Um BCrypt**, inclusive para e-mail sem conta (contra um hash fictício, mesmo tempo).
4. Senha errada, e-mail sem conta ou conta não confirmada: `401 auth.invalid_credentials` e uma
   falha a mais no bloqueio. A falha que trava já responde `423`.
5. Segundo fator ligado: sem `code`, `401 auth.two_factor_required` (só quem acertou a senha chega
   aqui); com código errado, `401 auth.invalid_two_factor_code` e uma falha a mais no bloqueio.
6. Deu certo: zera o contador daquele endereço e emite os tokens.

## Bloqueio progressivo (achado A5, desde 2026-10-22)

O antigo "5 erros, 15 min" virava arma: bastava o e-mail da vítima para mantê-la travada. Agora
as falhas contam em **dois escopos**, guardados em `login_throttles`:

| Escopo | Chave | Trava depois de | Quem fica de fora |
|---|---|---|---|
| **Origem** | e-mail + endereço do cliente | 5 falhas | Só aquele endereço, para aquele e-mail. O dono, de qualquer outro lugar, continua entrando |
| **Conta** | e-mail, de qualquer endereço | 20 falhas | Todos. Só um ataque espalhado por vários endereços chega aqui |

- **Progressivo:** a primeira trava dura 15 min; enquanto as falhas continuam, cada trava dura o
  dobro da anterior (30 min, 1 h, 2 h...), até 24 h. Um dia sem falhas zera tudo. Quem errou a
  senha algumas vezes volta em minutos; quem tenta adivinhar fica exponencialmente mais lento.
- **Aviso ao dono:** quando trava, o dono recebe um e-mail dizendo até quando e se foi só uma rede
  ou de qualquer lugar (no máximo 1 aviso por hora; só para conta confirmada).
- **Não revela contas:** a chave é o e-mail, não a conta, e vale igual para e-mail sem conta. Um
  `423` não confirma mais que a conta existe. As chaves são SHA-256: a tabela não guarda e-mail nem
  IP em claro, e as linhas somem um dia depois da última falha.
- **O endereço** vem do BFF no header `X-Wallet-Client-Address` (o mesmo que o rate limit usa,
  com `WALLET_TRUSTED_PROXIES`). O core só aceita chamadas do BFF (chave de gateway), então pode
  confiar nesse header.
- A senha pedida de novo (excluir conta, trocar e-mail, ligar/desligar o 2FA) conta para o mesmo
  bloqueio: senha errada é `403 auth.wrong_password` (não 401, que o app trataria como sessão vencida).

Risco que sobra: um ataque de verdade espalhado por 4 ou mais endereços ainda consegue travar a
conta para todos (é a defesa contra adivinhação distribuída); o dono é avisado por e-mail.

## Custo do BCrypt (achado A4, desde 2026-10-22)

Todo login, cadastro e confirmação de senha custa um BCrypt. Além dos 20/min por IP do BFF:

- **Limite global:** no máximo N verificações de senha ao mesmo tempo (`PasswordHasher`, padrão
  metade dos processadores, `WALLET_PASSWORD_CHECK_CONCURRENCY`). Quem espera mais de 2 s recebe
  `429 auth.busy`; sincronização e leituras continuam com CPU.
- **Por e-mail, antes do hash:** o escopo "conta" do bloqueio é checado antes do BCrypt; um e-mail
  travado não custa hash nenhum, com ou sem conta.
- O cadastro faz o hash **antes** de abrir transação: nenhuma conexão do banco fica presa
  esperando a vez do BCrypt.

## Segundo fator (TOTP, desde 2026-10-22)

TOTP (RFC 6238: HMAC-SHA1, 6 dígitos, 30 s), opcional, ligado em Ajustes. Escolhido em vez de
passkey porque funciona igual no Flutter web, no Android e no Windows, sem WebAuthn.

1. **Ligar:** a senha de novo (um access token roubado não pode amarrar a conta ao celular do
   ladrão) → QR code (`otpauth://totp/Wallet:<e-mail>?secret=...&issuer=Wallet`) e a chave para
   digitar → o primeiro código do app, que prova que o app tem o segredo → **10 códigos de
   recuperação**, mostrados uma única vez.
2. **Entrar:** o login pede o código em qualquer plataforma. Aceita o passo atual e um de cada lado
   (relógio do celular um pouco adiantado), e cada passo vale **uma vez** (`totp_last_step`). Um
   código de recuperação entra no lugar do código do app e é gasto.
3. **Desligar:** senha + código (ou código de recuperação). Código errado é `403` (com sessão aberta,
   401 faria o app achar que a sessão venceu) e conta para o bloqueio.

- O segredo fica cifrado com a `WALLET_DATA_KEY` (`DataCipher`, AES-256-GCM), como as descrições das
  transações. Os códigos de recuperação têm 80 bits (16 caracteres do base32 de Crockford, sem I, L,
  O, U) e ficam só como SHA-256.
- Se a `WALLET_DATA_KEY` mudar, o segredo não abre mais: só os códigos de recuperação entram.

## Aceite dos Termos de Uso e da Política de Privacidade (L15, desde 2026-10-24)

O mecanismo não depende do texto final: o que se guarda é a **versão** dos textos e o momento.

- **No cadastro:** `acceptTerms` é obrigatório e precisa ser `true` (`@NotNull @AssertTrue`); sem isso, 400 `validation.failed` e nenhuma conta
  nasce. O core grava `users.terms_version` (a versão corrente) e `users.terms_accepted_at`. O cadastro mais recente de um e-mail ainda
  não confirmado vence, e leva o seu aceite junto. No app a caixa nasce **desmarcada** e sem ela o botão fica desligado.
- **Versão e textos:** `wallet.legal.terms-version` (padrão `2026-10-preliminar`, `WALLET_TERMS_VERSION`), `wallet.legal.terms-url` e
  `wallet.legal.privacy-url` (`WALLET_TERMS_URL`, `WALLET_PRIVACY_URL`; no deploy saem da landing, `https://<WALLET_DOMAIN>/termos.html` e
  `/privacidade.html`). Valor em branco volta ao padrão. Quando o advogado mudar os textos, muda-se a versão e todo mundo aceita de novo.
- **Quem tem versão antiga ou nula** (as contas de antes do L15, e todas quando os textos mudam): `GET /me` traz
  `termsAcceptanceRequired` (true quando a versão da pessoa não é a corrente), `termsVersion` (a corrente), `termsUrl` e `privacyUrl`. Depois de
  entrar, o app cobre a tela com um aviso que não fecha sem aceitar: "Atualizamos os Termos de Uso e a Política de Privacidade", com os links,
  a caixa desmarcada e o botão "Aceitar e continuar".
- **`POST /me/terms`** `{version}` (BFF: `/api/me/terms`) → **204** e grava a versão e o momento (aceitar duas vezes é inofensivo e guarda o
  primeiro momento). Versão diferente da corrente → **409 `legal.terms_outdated`** (os textos mudaram enquanto a pessoa lia): nada é gravado e o
  app recarrega o `/me`, que traz a versão nova.
- **Só o app obriga, por enquanto, e é uma decisão consciente:** o servidor informa se o aceite é necessário e **não bloqueia nenhuma rota**.
  Quem usar a API sem o app não é barrado. Bloquear no servidor é um passo a decidir.
- Log `[LEGAL]` só com o id do usuário e a versão, nunca o e-mail.

## Perfil (LGPD L11, desde 2026-10-22)

- `PUT /api/me` troca o nome.
- `POST /api/me/email` pede **a senha** e manda um link para o **novo** endereço. A troca só vale
  quando esse link é aberto, e aí o endereço antigo recebe um aviso com o novo. Enquanto isso,
  `GET /api/me` traz `pendingEmail`. Se o novo endereço já tem conta, a resposta é a mesma (`202`),
  o dono dele recebe o aviso de tentativa de cadastro e nenhum link sai.

## E-mails da conta

Módulo `mail` do core (porta `EmailSender`), SMTP genérico: qualquer provedor (Amazon SES no EC2 é
o candidato natural). Os e-mails saem **depois do commit** e numa virtual thread: o tempo do SMTP
(ou se um e-mail saiu ou não) nunca aparece no tempo da resposta. Textos em pt-BR, simples, sem nada
que um estranho tenha digitado (nem o nome).

| E-mail | Quando |
|---|---|
| Confirme seu e-mail | Cadastro e reenvio (link, 24 h) |
| Tentativa de cadastro | Cadastro (ou troca de e-mail) com um e-mail que já tem conta (1/h) |
| Conta bloqueada por um tempo | Quando o bloqueio trava (1/h) |
| Confirme seu novo e-mail | Troca de e-mail (link, 24 h) |
| Crie uma senha nova no Wallet | "Esqueci minha senha", só para conta confirmada (link, 1 h, até 3 por hora) |
| Sua senha do Wallet foi trocada | Depois de trocar ou redefinir a senha; sem link |
| O e-mail da sua conta foi trocado | Ao endereço antigo, quando a troca vale |

Sem `WALLET_SMTP_HOST`, fora de produção o e-mail vai para o **log** com aviso de que é só
desenvolvimento (a única exceção à regra de não logar token); com `SPRING_PROFILES_ACTIVE=prod` o
core não sobe sem SMTP, sem `WALLET_MAIL_FROM` ou sem `WALLET_PUBLIC_URL` (https).

## Modo pessoal (desde 2026-12-01)

O Wallet de uma pessoa só, no próprio PC: abre direto, **sem cadastro nem login**, como dono da única
conta. Chave `wallet.personal-mode.enabled` (`WALLET_PERSONAL_MODE`), **ligada por padrão fora de
produção**, no core **e** no BFF (o mesmo valor nos dois). Quem liga contas bancárias reais ali precisa
de uma garantia: nada sai para a internet, nem com a porta aberta no roteador ou com IPv6 público.

**Guarda de produção.** Com `SPRING_PROFILES_ACTIVE=prod` e o modo ligado, nem o core nem o BFF sobem
(`IllegalStateException` dizendo `WALLET_PERSONAL_MODE=false`), no padrão de `ConnectionConfig`. O
`deploy/compose.yaml` passa `WALLET_PERSONAL_MODE: "false"` aos dois. O BFF também não sobe com o modo
ligado e `WALLET_TRUSTED_PROXIES` preenchida: atrás de um proxy toda conexão parece local.

**Entrada: `POST /api/auth/personal` (BFF) -> `POST /internal/auth/personal` (core).** Sem corpo.

| Onde | Regra |
|---|---|
| BFF | Exige `X-Wallet-Client` como o login (`auth.client_required`). Modo desligado: 404 `auth.personal_mode_off`, sem chamar o core. Ligado: só se o endereço da conexão (`getRemoteAddr`, o par TCP de verdade: `forward-headers-strategy: none`) for **loopback**; senão 403 `auth.device_not_paired` (o tablet usa esse código para o pareamento, que vem depois). Repassa ao core e devolve só o access token para qualquer cliente, web incluído, **sem cookie**. |
| Core | `PersonalModeService`. Desligado: 404 `auth.personal_mode_off`. **0 usuários:** cria o dono (nome em `WALLET_OWNER_NAME`, padrão `Rafael`; e-mail fixo `dono@wallet.local`; e-mail já confirmado; `password_hash` de 32 bytes aleatórios descartados, então o login por senha é impossível; termos **não** aceitos, nada falso é gravado). Duas chamadas ao mesmo tempo usam `INSERT ... ON CONFLICT (email) DO NOTHING` e relêem: sobra um usuário só. **1 usuário:** é o dono, mesmo uma conta antiga (os dados ficam). **2 ou mais:** 409 `auth.personal_mode_ambiguous` e log `[SECURITY]` só com a contagem. Sem senha, sem 2FA, sem `LoginThrottle`; grava o registro de acesso (`LOGIN`). |
| Tokens | **Só o access token** (15 min); os campos de refresh vão nulos e nada de refresh token é criado. O app pede um access novo a cada 401, na mesma rota, com o mesmo single-flight. |

**Filtro de rede local (`LocalNetworkOnlyFilter`, BFF).** Com o modo ligado é o primeiro filtro depois do
`TraceIdFilter`, antes do limite de requisições e do limite de corpo, e vale para a porta pública inteira
(`/livez` incluído). Aceita o endereço da conexão se for loopback (`127.0.0.0/8`, `::1`), IPv4 privado
(`10/8`, `172.16/12`, `192.168/16`), link-local (`169.254/16`, `fe80::/10`) ou IPv6 ULA (`fc00::/7`);
IPv4 dentro de IPv6 (`::ffff:a.b.c.d`) vale pelo IPv4. Qualquer outro: 403 `network.not_local`, log
`[SECURITY]` sem o endereço e no máximo um por minuto (varredura não enche o log). Header
`X-Forwarded-For` não conta: só a conexão. A regra mora em `LocalAddresses` (classe pura, testada).

**Host pedido (DNS rebinding).** Depois do endereço de origem, o host do pedido (`getServerName`, o header
`Host` sem a porta) tem de ser `localhost` (qualquer caixa) ou um IP literal (IPv4 com 4 números, ou IPv6 com ou
sem colchetes); qualquer outro nome recebe 403 `network.host_not_allowed`, `/livez` incluído, sem resolver DNS.
Sem isso, um site aberto no navegador do PC faz o próprio domínio resolver para `127.0.0.1`: a conexão vem do
loopback e, para o navegador, é a mesma origem (sem CORS), então a página pegaria o token em
`/api/auth/personal` e leria os dados. Efeito prático: no app, o servidor tem de ser `localhost` ou o IP do PC
(`192.168.x.x:8080`), nunca um nome como `meu-pc.local`.

**Rotas que não existem no modo pessoal** (`PersonalModeRoutesFilter`): respondem 404 `auth.personal_mode`
sem chamar o core: cadastro, login, `email/confirm`, `email/resend`, `password/forgot`, `password/reset`,
as páginas `/email/**` e `/password/**`, a lista de espera (rotas e páginas) e o webhook da Pluggy. `refresh`
e `logout` ficam como estão. No core, o comando `--wallet.webhooks.register=true` **falha** com o modo ligado:
registrar publicaria um endereço na Pluggy.

**No app:** `restore()` tenta `/api/auth/personal` antes de tudo. 200 = `isPersonal` (apaga qualquer
refresh token guardado e não guarda nenhum). 404 = modo desligado, segue o fluxo de sempre. 403
`auth.device_not_paired` = tela `/not-paired` ("Este aparelho ainda não tem acesso", com o editor de
"Servidor" e "Tentar de novo"). Sem rede, 429, 5xx, 409 `auth.personal_mode_ambiguous` ou 403
`network.not_local` = "servidor inalcançável" (a tela diz o motivo nos dois últimos). Com `isPersonal` não há
aceite de termos nem fim de sessão por inatividade, e Ajustes esconde e-mail, senha, 2FA, códigos de
recuperação, sessão no navegador, "Sair" e "Excluir conta". O código de login, cadastro e "esqueci a senha"
continua para o modo normal.

## Códigos de erro da identidade

| Código | Status | Quando | O app diz |
|---|---|---|---|
| `auth.invalid_credentials` | 401 | E-mail sem conta, senha errada ou conta não confirmada (os três iguais) | "E-mail ou senha incorretos. Se você acabou de criar a conta, abra antes o link..." |
| `auth.two_factor_required` | 401 | Senha certa, 2FA ligado e sem `code` | Mostra o campo Código |
| `auth.invalid_two_factor_code` | 401 no login, 403 ao desligar e ao pedir códigos novos | Código do app ou de recuperação errado (conta para o bloqueio) | "Código incorreto..." |
| `auth.locked` | 423 | E-mail travado (de um endereço ou de todos), com `lockedUntil` | "Tente de novo às 17:15" |
| `auth.busy` | 429 | Verificações de senha demais ao mesmo tempo | "O Wallet está com muito movimento agora. Tente de novo em alguns segundos." (a mesma frase do `service.busy`) |
| `legal.terms_outdated` | 409 | `POST /me/terms` com uma versão que não é a corrente | "Os textos mudaram de novo. Leia a versão atual e aceite de novo." |
| `auth.wrong_password` | 403 | Senha pedida de novo (excluir, trocar e-mail, trocar senha, 2FA, códigos novos) errada | "Senha incorreta..." |
| `auth.link_invalid` | 422 (confirmação de e-mail e redefinição de senha) | Link desconhecido, vencido, já usado, trocado por um mais novo ou de outra finalidade | A página do link explica |
| `auth.email_taken` | 409 | Ao abrir o link de troca, o novo endereço já ganhou conta | A página do link explica |
| `auth.email_unchanged` | 422 | Troca para o e-mail que a conta já tem | "Esse já é o e-mail da conta." |
| `two_factor.invalid_code` | 422 | Primeiro código, ao ligar, não confere | "Confira o horário do celular..." |
| `two_factor.not_set_up` / `already_enabled` / `not_enabled` | 409 | Ordem errada dos passos do 2FA | Frase própria |
| `service.busy` | 503 | Rota cheia no BFF ou no core (bulkhead), com `Retry-After` | A mesma frase de `auth.busy` |
| `auth.personal_mode_off` | 404 | `POST /api/auth/personal` com o modo pessoal desligado | O app segue o login normal |
| `auth.personal_mode_ambiguous` | 409 | Modo pessoal com 2 ou mais contas no banco | "O modo pessoal precisa de exatamente uma conta no banco." |
| `auth.personal_mode` | 404 | Rota do modo normal (cadastro, login, links, lista de espera, webhook) com o modo pessoal ligado | Não chega ao usuário |
| `auth.device_not_paired` | 403 | Modo pessoal, aparelho da rede local que não é o próprio PC | Tela "Este aparelho ainda não tem acesso" |
| `network.not_local` | 403 | Modo pessoal, conexão de fora do PC e da rede local (qualquer rota) | "Este servidor só atende aparelhos da sua rede." |
| `network.host_not_allowed` | 403 | Modo pessoal, pedido cujo host é um nome que não seja `localhost` (qualquer rota) | "Use o endereço IP do PC ou localhost para falar com o Wallet." |
| `auth.unauthenticated` | 401 | Sem token, token vencido, sem a audience certa, ou de usuário que não existe mais | Renova a sessão ou volta ao login |

Sumiu: `auth.email_taken` no **cadastro** (era o 409 que revelava contas); o cadastro agora é
sempre 202.

## Proteções por plataforma

- **Celular:** biometria ao voltar ao app depois de 5 min em segundo plano (`local_auth`).
- **Navegador:** sessão expira após 30 min sem uso; CORS restrito à origem do app;
  `login`, `refresh` e `logout` exigem o header `X-Wallet-Client` (proteção CSRF). Segundo fator
  disponível desde 2026-10-22.
- **Limites no BFF:** 20 requisições por minuto por IP em `/api/auth/**` (login, cadastro,
  confirmação, reenvio), 20 por minuto **por usuário** nas rotas que pedem senha ou código de novo
  (`/api/me/email`, `/api/me/two-factor/**`, `DELETE /api/me`), 300 por usuário no resto
  (`429 rate_limit.exceeded` com `Retry-After`).

Ver [[App Flutter]] e [[Modelo de Dados]].
