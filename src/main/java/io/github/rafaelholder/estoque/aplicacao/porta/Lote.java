package io.github.rafaelholder.estoque.aplicacao.porta;

import java.time.LocalDate;
import java.util.UUID;

public record Lote(UUID id, UUID produtoId, String codigo, LocalDate validade) {}
