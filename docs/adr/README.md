# Registros de decisão (ADR)

Uma decisão por arquivo: contexto, decisão, alternativas descartadas e consequências.

| Nº | Decisão |
|---|---|
| [0001](0001-arquitetura-hexagonal.md) | Arquitetura hexagonal com fronteiras checadas pelo ArchUnit |
| [0002](0002-jdbc-em-vez-de-jpa.md) | JDBC explícito (`JdbcClient`) em vez de JPA |
| [0003](0003-quantidade-inteira.md) | Quantidade inteira na menor unidade |
| [0004](0004-concorrencia.md) | READ COMMITTED com travas explícitas, ordem global de travas e `UPDATE` condicional |
| [0005](0005-keycloak-emissor-e-jwks.md) | Emissor público validado, chaves buscadas pelo endereço interno |
| [0006](0006-outbox-transacional.md) | Outbox transacional e consumidor idempotente |
| [0007](0007-filtros-opcionais.md) | Filtros opcionais montados no SQL, sem `(:x IS NULL OR ...)` |
