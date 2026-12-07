package io.github.rafaelholder.estoque.dominio;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * RN-02: a saída consome primeiro o lote que vence primeiro (First Expired, First Out). Lotes sem
 * validade vão por último. RN-09: lote vencido não sai. RN-01: se o disponível não cobre o pedido,
 * nada é alocado.
 */
public final class RegraFefo {

  /** Um lote com saldo num depósito. Disponível = quantidade - reservado (RN-10). */
  public record LoteDisponivel(UUID saldoId, UUID loteId, LocalDate validade, long disponivel) {}

  /** Quanto tirar de cada saldo. */
  public record Alocacao(UUID saldoId, UUID loteId, long quantidade) {}

  private static final Comparator<LoteDisponivel> ORDEM_FEFO =
      Comparator.comparing(
              LoteDisponivel::validade, Comparator.nullsLast(Comparator.<LocalDate>naturalOrder()))
          .thenComparing(l -> l.loteId().toString());

  private RegraFefo() {}

  public static boolean vencido(LocalDate validade, LocalDate hoje) {
    return validade != null && validade.isBefore(hoje);
  }

  public static List<Alocacao> alocar(List<LoteDisponivel> lotes, long quantidade, LocalDate hoje) {
    Quantidades.exigirPositiva(quantidade);
    List<LoteDisponivel> elegiveis =
        lotes.stream()
            .filter(l -> l.disponivel() > 0)
            .filter(l -> !vencido(l.validade(), hoje))
            .sorted(ORDEM_FEFO)
            .toList();
    long disponivel = elegiveis.stream().mapToLong(LoteDisponivel::disponivel).sum();
    if (disponivel < quantidade) {
      long bloqueado =
          lotes.stream()
              .filter(l -> l.disponivel() > 0 && vencido(l.validade(), hoje))
              .mapToLong(LoteDisponivel::disponivel)
              .sum();
      String sufixo =
          bloqueado > 0
              ? " (%d em lotes vencidos, bloqueados pela RN-09)".formatted(bloqueado)
              : "";
      throw new RegraDeNegocioException(
          Violacao.SALDO_INSUFICIENTE,
          "Saldo disponível %d; solicitado %d%s".formatted(disponivel, quantidade, sufixo));
    }
    List<Alocacao> alocacoes = new ArrayList<>();
    long restante = quantidade;
    for (LoteDisponivel lote : elegiveis) {
      if (restante == 0) {
        break;
      }
      long tirar = Math.min(restante, lote.disponivel());
      alocacoes.add(new Alocacao(lote.saldoId(), lote.loteId(), tirar));
      restante -= tirar;
    }
    return List.copyOf(alocacoes);
  }
}
