# 0001: Arquitetura hexagonal com fronteiras checadas

**Situação:** aceita.

## Contexto

As regras de estoque (FEFO, segregação de funções, ponto de reposição) são o que o projeto tem de
mais valioso e o que mais precisa de teste. Misturadas com Spring, SQL e HTTP, ficam caras de
testar e fáceis de quebrar sem perceber.

## Decisão

Três camadas em pacotes:

- `dominio`: regras puras em Java, sem Spring nem banco (`RegraFefo`, `PoliticaAjuste`, `PoliticaReposicao`).
- `aplicacao`: casos de uso e portas (interfaces) que o domínio precisa do mundo (`SaldoPorta`, `OutboxPorta`...).
- `adaptadores`: web, persistência, segurança, mensageria e agendamento implementam ou chamam as portas.

O `ArquiteturaTest` (ArchUnit) faz o build falhar se `dominio` importar Spring ou `adaptadores`,
se `aplicacao` importar `adaptadores` ou se um controller falar direto com um repositório.

## Alternativas descartadas

- Camadas por tipo técnico (`controller/service/repository`): simples, mas nada impede a regra de
  vazar para o controller ou para o SQL.
- Módulos Maven separados por camada: fronteira mais forte, porém pesa demais para um serviço deste tamanho.

## Consequências

- As regras são testadas em milissegundos (`RegraFefoTest`, `PoliticasTest`, jqwik).
- Há mais interfaces e records do que num CRUD; é o preço da fronteira.
