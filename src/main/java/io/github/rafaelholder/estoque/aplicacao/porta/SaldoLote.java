package io.github.rafaelholder.estoque.aplicacao.porta;

import java.time.LocalDate;
import java.util.UUID;

/** Saldo de um lote num depósito. disponivel = quantidade - reservado (RN-10). */
public record SaldoLote(
    UUID saldoId,
    UUID produtoId,
    String sku,
    UUID loteId,
    String lote,
    LocalDate validade,
    long quantidade,
    long reservado,
    long disponivel) {}
