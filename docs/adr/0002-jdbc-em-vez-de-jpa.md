# 0002: JDBC explícito em vez de JPA

**Situação:** aceita. Muda o plano inicial, que previa Spring Data JPA nos agregados e SQL nativo só no saldo.

## Contexto

O núcleo do sistema são operações de saldo concorrentes: `UPDATE ... WHERE disponivel >= :q`,
`SELECT ... FOR UPDATE ORDER BY id`, `FOR UPDATE SKIP LOCKED`, `INSERT ... ON CONFLICT DO NOTHING`.
Com JPA, essas partes já seriam SQL nativo, e o resto (cadastro de produto, consultas com JOIN)
é pequeno. Manter os dois modelos teria um custo real: cache de primeiro nível escondendo o
estado do banco, *flush* em momento implícito e N+1 por associação preguiçosa.

## Decisão

Todo acesso ao banco usa `JdbcClient` com SQL escrito à mão, parâmetros nomeados e mapeamento
para records. O lock otimista do produto é explícito (`WHERE versao = :versao`, 0 linhas = 412).

## Alternativas descartadas

- JPA + SQL nativo nos pontos quentes: dois modelos mentais para o mesmo banco.
- jOOQ: SQL tipado e ótimo, porém mais uma ferramenta de geração de código no build.

## Consequências

- Cada consulta é visível, testável com `EXPLAIN` (ver [arquitetura](../arquitetura.md)) e contada
  no `ConsultasEficientesTest`.
- Mudança de schema exige mudar o SQL à mão; os testes de integração rodam contra o Postgres real
  com as migrações, então uma coluna errada quebra o build.
