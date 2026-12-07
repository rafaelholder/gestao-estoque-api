# 0006: Outbox transacional e consumidor idempotente

**Situação:** aceita.

## Contexto

A RN-07 manda avisar compras quando o saldo cruza o ponto de reposição. Publicar no RabbitMQ
dentro da transação da saída cria dois problemas: se o commit falhar, o aviso já saiu; se a
publicação falhar depois do commit, o aviso se perde.

## Decisão

- A saída grava o evento na tabela `outbox` **na mesma transação** que muda o saldo.
- Um job lê os pendentes com `FOR UPDATE SKIP LOCKED`, publica com *publisher confirms* e marca
  `publicado_em`. Entrega pelo menos uma vez.
- O consumidor registra o `evento_id` em `evento_processado` (inbox) na mesma transação do
  e-mail: a reentrega não gera e-mail duplicado. Falha repetida vai para a fila `estoque.reposicao.dlq`.

## Consequências

- `ReposicaoTest` confere que um cruzamento gera exatamente um e-mail no Mailpit.
- O aviso tem latência de alguns segundos (intervalo do job), aceitável para reposição.
