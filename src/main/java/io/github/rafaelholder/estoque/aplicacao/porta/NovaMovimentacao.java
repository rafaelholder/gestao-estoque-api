package io.github.rafaelholder.estoque.aplicacao.porta;

import io.github.rafaelholder.estoque.dominio.TipoMovimentacao;
import java.util.UUID;

public record NovaMovimentacao(
    UUID id,
    UUID operacaoId,
    TipoMovimentacao tipo,
    int sinal,
    UUID depositoId,
    UUID produtoId,
    UUID loteId,
    long quantidade,
    UUID estornoDe,
    String referencia,
    String motivo,
    String usuarioId) {}
