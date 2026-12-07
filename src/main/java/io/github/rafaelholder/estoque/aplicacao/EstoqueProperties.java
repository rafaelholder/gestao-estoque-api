package io.github.rafaelholder.estoque.aplicacao;

import java.time.Duration;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Parâmetros das regras de negócio, todos com valor padrão e sobrescrevíveis por ambiente. */
@ConfigurationProperties("estoque")
public record EstoqueProperties(
    @DefaultValue("America/Sao_Paulo") ZoneId fusoHorario,
    @DefaultValue Reserva reserva,
    @DefaultValue Ajuste ajuste) {

  /** RN-06: quanto tempo uma reserva segura o estoque. */
  public record Reserva(@DefaultValue("30m") Duration validade) {}

  /** RN-05: acima deste percentual do saldo do lote, o ajuste precisa de aprovação. */
  public record Ajuste(@DefaultValue("5") int limitePercentualSemAprovacao) {}
}
