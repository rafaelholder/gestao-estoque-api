package io.github.rafaelholder.estoque.aplicacao;

import io.github.rafaelholder.estoque.aplicacao.porta.ItemReserva;
import io.github.rafaelholder.estoque.dominio.StatusReserva;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record ReservaResultado(
    UUID id,
    StatusReserva status,
    UUID depositoId,
    UUID produtoId,
    long quantidade,
    OffsetDateTime expiraEm,
    List<ItemReserva> itens,
    UUID operacaoId) {}
