package io.github.rafaelholder.estoque.adaptadores.web;

import io.github.rafaelholder.estoque.dominio.UnidadeMedida;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Corpos aceitos pela API. Só os campos listados entram: campo desconhecido é recusado (proteção
 * contra mass assignment, OWASP API3). Limites de tamanho em tudo que é texto.
 */
final class Requisicoes {

  static final long QUANTIDADE_MAXIMA = 1_000_000_000L;

  private Requisicoes() {}

  record Entrada(
      @NotNull UUID produtoId,
      @NotBlank @Size(max = 40) @Pattern(regexp = "[A-Za-z0-9._-]+") String lote,
      LocalDate validade,
      @NotNull @Positive @Max(QUANTIDADE_MAXIMA) Long quantidade,
      @Size(max = 80) String referencia) {}

  record Saida(
      @NotNull UUID produtoId,
      @NotNull @Positive @Max(QUANTIDADE_MAXIMA) Long quantidade,
      @Size(max = 80) String referencia) {}

  record Transferencia(
      @NotNull UUID origemId,
      @NotNull UUID destinoId,
      @NotNull UUID produtoId,
      @NotNull @Positive @Max(QUANTIDADE_MAXIMA) Long quantidade,
      @Size(max = 80) String referencia) {}

  record Estorno(@NotBlank @Size(min = 10, max = 300) String motivo) {}

  record Ajuste(
      @NotNull UUID produtoId,
      @NotNull UUID loteId,
      @NotNull @Min(-QUANTIDADE_MAXIMA) @Max(QUANTIDADE_MAXIMA) Long delta,
      @NotBlank @Size(min = 10, max = 300) String motivo) {

    @AssertTrue(message = "delta não pode ser zero")
    boolean isDeltaDiferenteDeZero() {
      return delta == null || delta != 0;
    }
  }

  record Decisao(@NotNull Boolean aprovar) {}

  record Reserva(
      @NotNull UUID produtoId,
      @NotNull @Positive @Max(QUANTIDADE_MAXIMA) Long quantidade,
      @Size(max = 80) String referencia) {}

  record NovoProduto(
      @NotBlank @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9-]{1,39}$") String sku,
      @NotBlank @Size(max = 160) String nome,
      @NotNull UnidadeMedida unidadeMedida,
      @NotNull @PositiveOrZero @Max(QUANTIDADE_MAXIMA) Long pontoReposicao,
      boolean controlaValidade) {}

  record AtualizacaoProduto(
      @NotBlank @Size(max = 160) String nome,
      @NotNull @PositiveOrZero @Max(QUANTIDADE_MAXIMA) Long pontoReposicao,
      @NotNull Boolean controlaValidade,
      @NotNull Boolean ativo) {}
}
