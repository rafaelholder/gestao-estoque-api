# 0007: Filtros opcionais montados no SQL

**Situação:** aceita, a partir de uma medição (ver [arquitetura](../arquitetura.md#consultas-medidas)).

## Contexto

As listagens tinham filtros opcionais escritos como `AND (CAST(:produto AS uuid) IS NULL OR
s.produto_id = :produto)`. Funciona e é um SQL só. Mas o driver JDBC do Postgres passa a usar
*prepared statement* no servidor depois de 5 execuções, e o Postgres pode trocar para um plano
genérico, que não sabe se o parâmetro é nulo: a condição deixa de ser *Index Cond* e vira filtro.

Medido com 300 mil movimentações e plano genérico forçado:

- histórico com cursor no meio: 150 mil linhas descartadas por filtro, 25,7 ms;
- saldo de um produto: seq scan em 20 mil saldos, 5,1 ms.

## Decisão

A classe `Filtros` monta o `WHERE` só com as condições presentes. Cada condição é um trecho fixo do
código e o valor do usuário continua indo apenas como parâmetro (nada de concatenar entrada).

## Consequências

- Mesmas consultas, plano genérico: 1,2 ms e 0,14 ms, com *Index Cond*.
- Até 4 formas de SQL por listagem, cada uma com o seu plano em cache. Aceitável.
