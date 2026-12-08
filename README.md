# gestao-estoque-api

API de gestão de estoque multi-depósito com regras de negócio explícitas, concorrência segura e
segurança por padrão. Java 25, Spring Boot 4, PostgreSQL 18, Keycloak, RabbitMQ.

O problema: várias pessoas movimentam o mesmo estoque ao mesmo tempo, lotes vencem, ajustes de
inventário são uma porta para fraude, e um pedido repetido pela rede não pode baixar o estoque
duas vezes. Este projeto trata cada um desses pontos como regra numerada, com teste que a prova.

## Início rápido

Pré-requisitos: Docker Desktop ligado e PowerShell 7 (ou bash). Nada mais: o build roda dentro do Docker.

Depois de clonar, ative o bloqueio de segredos no commit (uma vez por clone):

```powershell
git config core.hooksPath .githooks
```

```powershell
./scripts/gerar-env.ps1          # cria o .env com senhas aleatórias (fica fora do Git)
docker compose up -d --wait      # sobe tudo, aplica migrações e seed sintético
./scripts/smoke.ps1              # confere o fluxo principal de ponta a ponta
```

| O quê | Onde |
|---|---|
| Swagger UI (botão Authorize, login com um usuário abaixo) | http://localhost:8080/swagger-ui.html |
| Keycloak (admin / `KC_ADMIN_PASSWORD` do `.env`) | http://localhost:8180 |
| Mailpit (e-mails de reposição) | http://localhost:8025 |
| RabbitMQ (estoque / `RABBITMQ_PASSWORD`) | http://localhost:15672 |

Usuários de teste (senhas no `.env`, variáveis `KC_SENHA_*`):

| Usuário | Papel | Depósitos |
|---|---|---|
| `operador` | OPERADOR | CD Recife e Loja Boa Viagem (Olinda fica fora, para ver o 404) |
| `gestor`, `gestor2` | GESTOR | todos (dois gestores para a aprovação de ajuste) |
| `auditor` | AUDITOR | todos, só leitura |

Token pela linha de comando e a coleção pronta em [`http/estoque.http`](http/estoque.http):

```powershell
$t = ./scripts/token.ps1 -Usuario gestor
Invoke-RestMethod http://localhost:8080/api/v1/depositos -Headers @{ Authorization = "Bearer $t" }
```

## O que a API faz

| Recurso | Rotas |
|---|---|
| Depósitos e saldos | `GET /api/v1/depositos`, `.../{id}/saldos`, `.../{id}/movimentacoes` (cursor) |
| Movimentações | `POST .../{id}/entradas`, `.../{id}/saidas`, `/api/v1/transferencias`, `/api/v1/operacoes/{id}/estorno`, `GET /api/v1/operacoes/{id}` |
| Reservas | `POST .../{id}/reservas`, `/api/v1/reservas/{id}/consumo`, `.../cancelamento` |
| Ajustes | `POST .../{id}/ajustes`, `/api/v1/ajustes/{id}/decisao` |
| Produtos | `POST/GET /api/v1/produtos`, `GET/PUT /api/v1/produtos/{id}` (ETag e If-Match) |
| Auditoria | `GET /api/v1/auditoria` |

Todo POST exige `Idempotency-Key`. As regras (RN-01 a RN-10), os papéis e os códigos de erro
estão em [`docs/regras-de-negocio.md`](docs/regras-de-negocio.md).

## Arquitetura

```mermaid
flowchart LR
  u[Operador, gestor, auditor] -- OIDC --> kc[Keycloak]
  u -- Bearer JWT --> api[gestao-estoque-api]
  api -. JWKS .-> kc
  api -- JDBC --> pg[(PostgreSQL 18)]
  api -- outbox --> mq[[RabbitMQ]] --> api
  api -- SMTP --> mail[Mailpit]
```

Hexagonal: `dominio` (regras puras) e `aplicacao` (casos de uso e portas) não conhecem Spring
Web, SQL nem RabbitMQ; os `adaptadores` sim. O ArchUnit faz o build falhar se a fronteira vazar.
Diagramas de componentes e de sequência, o desenho do banco e as consultas medidas com
`EXPLAIN ANALYZE` estão em [`docs/arquitetura.md`](docs/arquitetura.md).

### Decisões principais

| Decisão | Por quê | ADR |
|---|---|---|
| JDBC explícito em vez de JPA | O núcleo é SQL de concorrência (`FOR UPDATE`, `SKIP LOCKED`, `UPDATE` condicional); um modelo só | [0002](docs/adr/0002-jdbc-em-vez-de-jpa.md) |
| Quantidade inteira na menor unidade | Sem arredondamento; invariantes exatas | [0003](docs/adr/0003-quantidade-inteira.md) |
| Ordem global de travas + `UPDATE` condicional | Sem saldo negativo e sem deadlock, provado com 50 threads | [0004](docs/adr/0004-concorrencia.md) |
| Emissor público, chaves pelo endereço interno | Token emitido em `localhost` validado dentro do Compose | [0005](docs/adr/0005-keycloak-emissor-e-jwks.md) |
| Outbox transacional | Evento sai se e somente se a transação confirmou | [0006](docs/adr/0006-outbox-transacional.md) |
| Filtros opcionais montados no SQL | O plano genérico do JDBC deixava de usar índice (medido) | [0007](docs/adr/0007-filtros-opcionais.md) |

## Segurança

Resource server OIDC com validação de assinatura, emissor e audiência; papéis por rota; vínculo
usuário-depósito checado em todo acesso (BOLA devolve 404); segregação de funções no ajuste;
trilha de auditoria imutável no banco; usuário de banco sem DDL nem `DELETE`; limite de
requisições por usuário; erros sem detalhe interno; contêineres não-root e somente leitura.
Modelo STRIDE e a tabela controle, ameaça, referência e teste: [`docs/seguranca.md`](docs/seguranca.md).

## Testes

```powershell
./mvnw verify     # precisa do Docker: Testcontainers sobe Postgres, RabbitMQ, Mailpit e Keycloak
```

132 testes: domínio e propriedades (jqwik), integração contra os serviços reais, matriz de
autorização, concorrência com largada simultânea, autenticação com Keycloak real e arquitetura.
Cada teste de regra leva o número no nome (`rn04_dezEstornosSimultaneosDaMesmaOperacaoViramUm`).
O build também roda o Spotless (formatação) e falha com cobertura de linhas abaixo de 80% em
`dominio` e `aplicacao` (hoje 100% e 95,7%).

## CI

| Workflow | O que faz |
|---|---|
| `ci.yml` | Formatação, `./mvnw verify` com Testcontainers, relatório de testes e de cobertura |
| `seguranca.yml` | Semgrep, Gitleaks (histórico inteiro), osv-scanner, hadolint, Trivy na imagem, SBOM CycloneDX |
| `compose-smoke.yml` | `docker compose up --wait` com `.env` gerado no runner e o smoke test |
| `codeql.yml` | CodeQL; só roda quando o repositório for público |

Ações fixadas por SHA, permissões mínimas, Dependabot semanal para Maven, Docker e Actions.

### Vazamento de segredos

Três barreiras, todas com o mesmo [`.gitleaks.toml`](.gitleaks.toml) (regras padrão do Gitleaks
mais senha em URL de conexão, senha real das variáveis do `.env` e senha fixa no realm):

1. **Antes do commit:** `.githooks/pre-commit` roda o Gitleaks no que está no stage e bloqueia o commit.
2. **No CI:** `seguranca.yml` varre todos os commits do histórico a cada push e pull request.
3. **No GitHub:** secret scanning com proteção de push, que recusa o push com um segredo conhecido.

## Se der erro

| Sintoma | Causa provável | O que fazer |
|---|---|---|
| `required variable POSTGRES_PASSWORD is missing` | Falta o `.env` | `./scripts/gerar-env.ps1` |
| `error during connect` / `Cannot connect to the Docker daemon` | Docker Desktop desligado | Ligar o Docker Desktop e repetir |
| `Bind for 127.0.0.1:8080 failed: port is already allocated` | Porta ocupada (8080, 8180, 8025 ou 15672) | Parar o outro processo ou mudar a porta no `docker-compose.yml` |
| `migrate` termina com erro de senha | `.env` regenerado com o volume antigo | `docker compose down -v` e subir de novo |
| 401 com um token que parecia válido | Token vencido (5 minutos) ou pedido em outro host que não `localhost:8180` | Gerar outro com `scripts/token.ps1` |
| 404 num depósito que existe | O usuário não está vinculado a ele (é o controle de BOLA) | Usar `gestor`, que vê todos |
| 503 com `Retry-After` | Banco ocupado (trava ou timeout) depois das retentativas | Repetir com a mesma `Idempotency-Key` |
| `./mvnw verify` falha com `Could not find a valid Docker environment` | Docker parado | Ligar o Docker; os testes de integração precisam dele |

Para inspecionar o banco: `docker compose exec postgres psql -U postgres -d estoque`.

## Dados

Todos os dados são sintéticos (`src/main/resources/db/seed/`). Nenhuma senha está no repositório:
o `.env` é gerado localmente e fica fora do Git.
