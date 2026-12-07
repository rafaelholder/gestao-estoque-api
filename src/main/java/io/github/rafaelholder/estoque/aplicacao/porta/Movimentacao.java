package io.github.rafaelholder.estoque.aplicacao.porta;

import io.github.rafaelholder.estoque.dominio.TipoMovimentacao;
import java.time.OffsetDateTime;
import java.util.UUID;

public record Movimentacao(
    UUID id,
    UUID operacaoId,
    TipoMovimentacao tipo,
    int sinal,
    UUID depositoId,
    UUID produtoId,
    String sku,
    UUID loteId,
    String lote,
    long quantidade,
    UUID estornoDe,
    String referencia,
    String motivo,
    String usuarioId,
    OffsetDateTime criadoEm) {}
