package io.github.rafaelholder.estoque.aplicacao.porta;

import io.github.rafaelholder.estoque.dominio.RegraFefo;
import java.time.LocalDate;
import java.util.UUID;

public record SaldoTravado(
    UUID id, UUID depositoId, UUID loteId, LocalDate validade, long quantidade, long reservado) {

  public long disponivel() {
    return quantidade - reservado;
  }

  public RegraFefo.LoteDisponivel comoLoteDisponivel() {
    return new RegraFefo.LoteDisponivel(id, loteId, validade, disponivel());
  }
}
