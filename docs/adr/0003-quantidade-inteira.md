# 0003: Quantidade inteira na menor unidade

**Situação:** aceita.

## Contexto

Estoque de granel (queijo, castanha, produto de limpeza) tem frações. `double` acumula erro de
arredondamento; `numeric` resolve, mas exige escala em todo lugar e complica o `CHECK` e o domínio.

## Decisão

Toda quantidade é `bigint`/`long` na menor unidade do produto: `UN`, `G` (gramas) ou `ML`.
Um queijo de 1,5 kg é 1500 G. A conversão para exibição é do cliente.

## Consequências

- Soma, comparação e invariantes (`quantidade >= 0`) são exatas.
- Teto de 1 bilhão por movimentação (`@Max`), para que a soma nunca chegue perto do limite do `long`.
- Não há produto vendido em fração de unidade (ex.: 0,5 UN); se surgir, vira outra unidade.
