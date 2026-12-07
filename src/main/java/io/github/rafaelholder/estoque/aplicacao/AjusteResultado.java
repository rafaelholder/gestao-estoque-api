package io.github.rafaelholder.estoque.aplicacao;

import io.github.rafaelholder.estoque.dominio.StatusAjuste;
import java.util.UUID;

public record AjusteResultado(
    UUID id,
    StatusAjuste status,
    UUID depositoId,
    UUID produtoId,
    UUID loteId,
    long delta,
    UUID operacaoId,
    String mensagem) {}
