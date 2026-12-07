# Regras de negócio

Cada regra tem um número. Os testes que a verificam levam o número no nome (`rn05_...`), então dá
para ir da regra ao teste com uma busca. As regras de cadastro usam o prefixo CAD.

As quantidades são inteiras, na menor unidade do produto (UN, G ou ML). Ver [ADR 0003](adr/0003-quantidade-inteira.md).

| Regra | Enunciado | Onde é garantida | Testes |
|---|---|---|---|
| **RN-01** Saldo nunca negativo | Uma saída, transferência, reserva ou ajuste negativo só acontece se houver saldo **disponível** suficiente. A recusa diz quanto há e quanto foi pedido. | Domínio (`RegraFefo`), `UPDATE` condicional no banco e `CHECK (quantidade >= 0)` como última barreira | `rn01_*` em `RegraFefoTest`, `MovimentacaoTest`, `AjusteTest`, `BancoDeDadosTest`, `ConcorrenciaTest` (50 saídas simultâneas de um saldo de 30) |
| **RN-02** Saída FEFO | A saída consome primeiro o lote que vence primeiro (*first expired, first out*); lote sem validade vai por último; empate decidido pelo id do lote. Uma saída pode consumir vários lotes. | `RegraFefo.alocar` (domínio puro) | `rn02_*` em `RegraFefoTest`, `RegraFefoPropriedadesTest` (jqwik), `MovimentacaoTest`, `ConcorrenciaTest` |
| **RN-03** Transferência atômica | Sai da origem e entra no destino na mesma transação, preservando lote e validade. Ou acontece tudo, ou nada. Origem e destino diferentes. | `MovimentacaoServico.transferir`; travas em ordem de id | `rn03_*` em `MovimentacaoTest` e `ConcorrenciaTest` (transferências cruzadas A para B e B para A) |
| **RN-04** Movimentação imutável | Movimentação não é alterada nem apagada; correção só por **estorno** (GESTOR, com motivo). Cada operação é estornada no máximo uma vez; estorno não é estornado; estorno de entrada já consumida é recusado (deixaria saldo negativo). | Gatilho no banco bloqueia `UPDATE`/`DELETE`/`TRUNCATE`, até para o dono do schema; `UNIQUE (estorno_de)` | `rn04_*` em `MovimentacaoTest`, `BancoDeDadosTest`, `ConcorrenciaTest` (10 estornos simultâneos viram um) |
| **RN-05** Ajuste com segregação de funções | Ajuste de inventário exige papel GESTOR e motivo descritivo (10 a 300 caracteres). Se o módulo do delta passar de 5% da quantidade do lote, o ajuste fica PENDENTE e só **outro** GESTOR aprova ou rejeita. | `PoliticaAjuste`, `CHECK (aprovador_id <> solicitante_id)` | `rn05_*` em `PoliticasTest` e `AjusteTest` |
| **RN-06** Reserva expira | A reserva separa estoque para um pedido por 30 minutos (configurável). Pode ser consumida (vira saída) ou cancelada. Vencida, um job devolve o estoque ao disponível; reserva vencida não é consumida. | `ReservaServico`; job com `FOR UPDATE SKIP LOCKED` | `rn06_*` em `ReservaTest` e `ConcorrenciaTest` (4 jobs ao mesmo tempo) |
| **RN-07** Ponto de reposição | Quando o disponível do produto no depósito **cruza** o ponto de reposição para baixo, sai um evento `estoque.reposicao-necessaria` e um e-mail para compras. Ficar abaixo sem cruzar de novo não repete o alerta. | `PoliticaReposicao`, outbox transacional, RabbitMQ, consumidor idempotente | `rn07_*` em `PoliticasTest` e `ReposicaoTest` (um e-mail só) |
| **RN-08** Idempotência | Todo comando (POST) exige o cabeçalho `Idempotency-Key` (8 a 80 caracteres `[A-Za-z0-9_-]`). A mesma chave do mesmo usuário com o mesmo corpo devolve a resposta original, com `Idempotent-Replayed: true`, sem repetir o efeito; com outro corpo, 422. Comando que falhou não gasta a chave. A chave vale 24 horas. | `ExecutorDeComandos` reserva a chave na mesma transação do comando | `rn08_*` em `IdempotenciaTest` e `ConcorrenciaTest` (20 requisições paralelas com a mesma chave) |
| **RN-09** Validade | Produto que controla validade exige validade na entrada; o mesmo lote não pode chegar com outra validade. Lote vencido não sai (vale até o dia da validade, inclusive, no fuso `America/Sao_Paulo`). | `RegraFefo`, `JdbcLoteRepositorio` | `rn09_*` em `RegraFefoTest` e `MovimentacaoTest` |
| **RN-10** Disponível | Disponível = quantidade - reservado. Saída, transferência e reserva olham o disponível, não a quantidade. | `CHECK (reservado <= quantidade)`; `UPDATE` condicional | `rn10_*` em `ReservaTest` |
| **CAD-01** SKU único | SKU de 2 a 40 caracteres, letras, números e hífen, guardado em maiúsculas; duplicado dá 409. | `UNIQUE` + `CHECK` no banco | `ProdutoTest` |
| **CAD-02** Produto inativo | Produto inativo continua consultável, mas não movimenta. | `ProdutoAtivo` | `ProdutoTest.produtoInativoNaoMovimenta` |

## Papéis

| Papel | Pode |
|---|---|
| OPERADOR | Consultar e movimentar (entrada, saída, transferência, reserva) nos depósitos aos quais está vinculado |
| GESTOR | Tudo do operador, mais cadastrar produtos, ajustar, aprovar ajuste de outro gestor e estornar |
| AUDITOR | Só leitura, inclusive a trilha de auditoria |

Além do papel, todo acesso a depósito confere o vínculo em `usuario_deposito`. Sem vínculo, a
resposta é 404 (não 403), para não revelar que o depósito existe (OWASP API1, BOLA).

## Erros

Os erros seguem a RFC 9457 (`application/problem+json`), em português, com `codigo` estável para
máquina, `regra` quando a recusa vem de uma regra acima e `correlationId` para achar o log.

| Situação | Status |
|---|---|
| Regra de negócio violada (saldo, validade, segregação) | 422 |
| Conflito de estado (estorno repetido, reserva já encerrada, SKU duplicado) | 409 |
| Corpo inválido ou campo desconhecido | 400, com a lista `erros` campo a campo |
| Sem `Idempotency-Key` / sem `If-Match` / versão desatualizada | 400 / 428 / 412 |
| Sem token / papel insuficiente / recurso fora do seu escopo | 401 / 403 / 404 |
| Limite de requisições | 429 com `Retry-After` |
| Banco ocupado (trava, deadlock, timeout) depois das retentativas | 503 com `Retry-After` |
