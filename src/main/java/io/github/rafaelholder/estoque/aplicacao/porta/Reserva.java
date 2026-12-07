package io.github.rafaelholder.estoque.aplicacao.porta;

import io.github.rafaelholder.estoque.dominio.StatusReserva;
import java.time.OffsetDateTime;
import java.util.UUID;

public record Reserva(
    UUID id,
    UUID depositoId,
    UUID produtoId,
    long quantidade,
    StatusReserva status,
    String referencia,
    String usuarioId,
    OffsetDateTime expiraEm) {}
