# Arquitetura

## Componentes

```mermaid
flowchart LR
  subgraph cliente[Clientes]
    sw[Swagger UI<br/>login PKCE]
    cli[Scripts e integrações]
  end
  kc[Keycloak 26<br/>realm estoque]
  subgraph api[gestao-estoque-api]
    web[adaptadores.web<br/>controllers, problem+json]
    seg[adaptadores.seguranca<br/>JWT, papéis, limite]
    app[aplicacao<br/>casos de uso + portas]
    dom[dominio<br/>FEFO, ajuste, reposição]
    per[adaptadores.persistencia<br/>JdbcClient]
    msg[adaptadores.mensageria<br/>outbox, consumidor]
    job[adaptadores.agendamento<br/>jobs]
  end
  pg[(PostgreSQL 18)]
  mq[[RabbitMQ 4]]
  mail[Mailpit<br/>SMTP local]

  sw -- token --> kc
  cli -- token --> kc
  sw & cli -- Bearer --> seg --> web --> app --> dom
  app --> per --> pg
  seg -. JWKS .-> kc
  job --> app
  job --> msg
  msg -- publica --> mq -- consome --> msg
  msg -- e-mail --> mail
```

## Fluxo de uma saída (RN-01, RN-02, RN-07, RN-08)

```mermaid
sequenceDiagram
  autonumber
  participant C as Cliente
  participant A as API
  participant DB as PostgreSQL
  participant J as Job da outbox
  participant MQ as RabbitMQ
  participant M as Mailpit
  C->>A: POST /depositos/{id}/saidas + Bearer + Idempotency-Key
  A->>A: valida JWT, papel, limite e corpo
  A->>DB: BEGIN; INSERT idempotencia ON CONFLICT DO NOTHING
  A->>DB: confere vínculo usuário-depósito
  A->>DB: SELECT saldos do produto FOR UPDATE ORDER BY id
  A->>A: RegraFefo.alocar (lote que vence primeiro, sem vencidos)
  A->>DB: UPDATE saldo ... WHERE disponível >= q (por lote)
  A->>DB: INSERT movimentacao, auditoria
  alt cruzou o ponto de reposição
    A->>DB: INSERT outbox (mesma transação)
  end
  A->>DB: guarda a resposta na chave; COMMIT
  A-->>C: 201 + movimentações
  J->>DB: SELECT outbox pendente FOR UPDATE SKIP LOCKED
  J->>MQ: publica (publisher confirm)
  J->>DB: marca publicado_em
  MQ->>A: consumidor de reposição
  A->>DB: INSERT evento_processado (inbox)
  A->>M: e-mail para compras
```

## Banco de dados

- **Livro-razão + saldo materializado.** `movimentacao` é só inclusão (o histórico); `saldo`
  (depósito, produto, lote) muda na mesma transação. Ler saldo custa uma linha, não uma soma.
  Depois de cada teste de integração, um *AfterEach* confere na base inteira que
  `saldo.quantidade = soma(sinal * quantidade)` das movimentações.
- **Invariantes no banco também:** `CHECK (quantidade >= 0)`, `CHECK (reservado <= quantidade)`,
  `UNIQUE (deposito_id, produto_id, lote_id)`, `UNIQUE (estorno_de)`, aprovador diferente do solicitante.
- **Dois usuários:** `estoque_owner` (dono do schema, só o Flyway) e `estoque_app` (a API, sem
  DDL e sem `DELETE` no histórico, com timeouts de sessão).
- **Ids UUIDv7**, gerados na aplicação: ordenados no tempo, então `ORDER BY id DESC` é a ordem
  cronológica e o índice B-tree cresce pelo fim.
- **Paginação por cursor (keyset)**, nunca `OFFSET`.

## Consultas medidas

Ambiente: Postgres 18 do Docker Compose, seed sintético mais um volume temporário criado dentro
de uma transação desfeita no fim (100 mil produtos, 20 mil saldos, 300 mil movimentações num
depósito), `ANALYZE` feito. As consultas são as mesmas do código, preparadas com
`plan_cache_mode = force_generic_plan`, porque é o plano genérico que o driver JDBC passa a usar
depois de 5 execuções do mesmo comando. O script está em `scripts/explain.sql`.

| Consulta | Antes (filtro opcional com `IS NULL OR`) | Depois ([ADR 0007](adr/0007-filtros-opcionais.md)) |
|---|---|---|
| Histórico, primeira página de 50 | Index Scan Backward na PK, 0,27 ms | Index Scan Backward na PK, 1,2 ms (execução única; abaixo de 2 ms a diferença é ruído) |
| Histórico, página com cursor no meio | Index Scan na PK com **150 000 linhas descartadas por filtro**, 25,7 ms | `Index Cond: (id < $3)`, 1,2 ms |
| Saldo de um produto no depósito | **Seq Scan** em `saldo`, 20 201 linhas descartadas, 5,1 ms | Index Scan em `saldo_produto_idx`, 0,14 ms |
| Busca de produto por trecho (`ILIKE '%caf%'`) | (sem índice trigram no SKU) | BitmapOr de `produto_nome_trgm_idx` e `produto_sku_trgm_idx`, 11,8 ms para 740 resultados |
| Trava FEFO (`FOR UPDATE ORDER BY id`) | Index Scan em `saldo_produto_idx`, 0,07 ms | igual |

Trecho do plano depois da mudança, histórico com cursor:

```text
Limit (actual time=... rows=50.00 loops=1)
  ->  Nested Loop
        ->  Index Scan Backward using movimentacao_pkey on movimentacao m (rows=50.00 loops=1)
              Index Cond: (id < $3)
        ->  Index Scan using produto_pkey on produto p (loops=50)
        ->  Index Scan using lote_pkey on lote l (loops=50)
Execution Time: 1.238 ms
```

Como todas as 300 mil movimentações estão num depósito só, o planejador prefere a PK ao índice
`(deposito_id, id DESC)`; com vários depósitos do mesmo tamanho, ele passa a usar o composto.
Isso é uma hipótese, não foi medido.

Sem N+1: `ConsultasEficientesTest` conta as queries de cada listagem (datasource-proxy) com 15
produtos no depósito e afirma 2 por listagem de depósito (vínculo + consulta com JOIN) e 1 por
listagem de produtos, qualquer que seja o tamanho da página.

## Testes

| Nível | O que cobre | Ferramenta |
|---|---|---|
| Domínio | FEFO, ajuste, reposição, ids; propriedades (nunca aloca mais que o pedido, nunca usa lote vencido) | JUnit 6, jqwik |
| Integração | API inteira contra Postgres, RabbitMQ e Mailpit reais, a aplicação conectada como `estoque_app` | Testcontainers, MockMvc |
| Segurança | Matriz rota x papel, BOLA, mass assignment, validação, cabeçalhos, limite | MockMvc + JWT simulado |
| Autenticação real | Tokens do Keycloak com o realm do Compose | testcontainers-keycloak |
| Concorrência | Largada simultânea contra o Postgres | ExecutorService + CountDownLatch |
| Arquitetura | Fronteiras da hexagonal | ArchUnit |
| Fumaça | Fluxo completo contra o Compose de pé | `scripts/smoke.ps1` / `smoke.sh` |

Cobertura de linhas (JaCoCo, `./mvnw verify` de 06/12/2026): `dominio` 100%, `aplicacao` 95,7%,
`adaptadores` entre 86% e 98%. O build falha se `dominio` ou `aplicacao` cair abaixo de 80%.
