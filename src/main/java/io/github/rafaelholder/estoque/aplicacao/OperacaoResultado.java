package io.github.rafaelholder.estoque.aplicacao;

import io.github.rafaelholder.estoque.aplicacao.porta.Movimentacao;
import java.util.List;
import java.util.UUID;

/** Uma operação agrupa as movimentações que ela gerou (ex.: uma saída FEFO em dois lotes). */
public record OperacaoResultado(UUID operacaoId, List<Movimentacao> movimentacoes) {}
