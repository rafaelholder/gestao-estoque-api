package io.github.rafaelholder.estoque.aplicacao.porta;

import java.util.UUID;

public record ItemReserva(UUID saldoId, UUID loteId, long quantidade) {}
