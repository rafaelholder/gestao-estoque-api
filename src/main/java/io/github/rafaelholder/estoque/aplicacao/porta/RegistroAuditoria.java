package io.github.rafaelholder.estoque.aplicacao.porta;

import java.time.OffsetDateTime;
import java.util.UUID;

public record RegistroAuditoria(
    UUID id,
    String usuarioId,
    String acao,
    String entidade,
    UUID entidadeId,
    String detalhe,
    String correlationId,
    OffsetDateTime criadoEm) {}
