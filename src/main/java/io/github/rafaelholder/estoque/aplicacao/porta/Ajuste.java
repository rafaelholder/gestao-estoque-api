package io.github.rafaelholder.estoque.aplicacao.porta;

import io.github.rafaelholder.estoque.dominio.StatusAjuste;
import java.util.UUID;

public record Ajuste(
    UUID id,
    UUID depositoId,
    UUID produtoId,
    UUID loteId,
    long delta,
    String motivo,
    StatusAjuste status,
    String solicitanteId,
    String aprovadorId,
    UUID operacaoId) {}
