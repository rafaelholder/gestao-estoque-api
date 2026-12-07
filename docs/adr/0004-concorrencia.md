# 0004: Concorrência com travas explícitas

**Situação:** aceita.

## Contexto

Várias pessoas e integrações movimentam o mesmo produto ao mesmo tempo. Os riscos: saldo negativo
por *lost update*, dupla baixa no mesmo lote, deadlock em transferências cruzadas, o mesmo pedido
processado duas vezes e jobs rodando em mais de uma instância.

## Decisão

Isolamento READ COMMITTED (padrão do Postgres) com controle explícito onde importa:

| Risco | Mecanismo |
|---|---|
| Saldo negativo | `UPDATE saldo SET quantidade = quantidade - :q WHERE id = :id AND quantidade - reservado >= :q`; 0 linhas = saldo insuficiente. `CHECK` no banco como última barreira. |
| Dupla baixa FEFO | `SELECT ... FOR UPDATE` das linhas de saldo do produto antes de alocar os lotes. |
| Deadlock | Toda operação trava as linhas de saldo **em ordem crescente de id**, inclusive origem e destino de uma transferência, numa única consulta. Ordem global elimina o ciclo. |
| Falha transitória | `Retentativa`: até 3 tentativas, só para SQLState 40001 (serialização) e 40P01 (deadlock). Seguro porque o comando é idempotente (RN-08). |
| Pedido repetido | Chave de idempotência reservada com `INSERT ... ON CONFLICT DO NOTHING` **na transação do comando**: a segunda requisição espera a primeira terminar e então devolve a mesma resposta. |
| Job em duas instâncias | `FOR UPDATE SKIP LOCKED` na expiração de reservas e no publicador da outbox, uma reserva por transação. |
| Edição concorrente de cadastro | Lock otimista por `versao`, exposto como `ETag`/`If-Match` (412). |

Limites por sessão do usuário `estoque_app`: `lock_timeout = 2s`, `statement_timeout = 5s`,
`idle_in_transaction_session_timeout = 30s`. Se estourarem, a API responde 503 com `Retry-After`.

## Alternativas descartadas

- SERIALIZABLE em tudo: correto, porém joga a resolução de conflito para retentativas em massa
  sob carga; aqui os conflitos são previsíveis e localizados no saldo.
- Lock distribuído (Redis, ShedLock): o Postgres já tem `SKIP LOCKED`, sem mais uma peça.

## Consequências

- `ConcorrenciaTest` prova cada linha da tabela com largada simultânea (CountDownLatch) contra o
  Postgres real: 50 saídas de um saldo de 30 dão exatamente 30 sucessos.
- Com threads virtuais, o gargalo é o pool do Hikari (20 conexões), dimensionado de propósito.
