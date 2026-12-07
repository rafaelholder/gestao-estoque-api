package io.github.rafaelholder.estoque.dominio;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rafaelholder.estoque.dominio.RegraFefo.Alocacao;
import io.github.rafaelholder.estoque.dominio.RegraFefo.LoteDisponivel;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.LongRange;

/**
 * Testes de propriedade: o jqwik gera centenas de combinações de lotes e quantidades e confere que
 * as invariantes valem em todas, não só nos exemplos escritos à mão.
 */
class RegraFefoPropriedadesTest {

  static final LocalDate HOJE = LocalDate.of(2026, 12, 6);

  @Provide
  Arbitrary<List<LoteDisponivel>> lotes() {
    Arbitrary<LocalDate> validade =
        Arbitraries.integers().between(-30, 365).map(HOJE::plusDays).injectNull(0.2);
    Arbitrary<Long> disponivel = Arbitraries.longs().between(0, 500);
    return Combinators.combine(validade, disponivel)
        .as((v, d) -> new LoteDisponivel(UUID.randomUUID(), UUID.randomUUID(), v, d))
        .list()
        .ofMaxSize(8);
  }

  @Property
  void nuncaAlocaMaisQueODisponivelDeCadaLoteNemLoteVencido(
      @ForAll("lotes") List<LoteDisponivel> lotes, @ForAll @LongRange(min = 1, max = 2000) long q) {
    Map<UUID, LoteDisponivel> porSaldo =
        lotes.stream().collect(Collectors.toMap(LoteDisponivel::saldoId, Function.identity()));
    long elegivel =
        lotes.stream()
            .filter(l -> !RegraFefo.vencido(l.validade(), HOJE))
            .mapToLong(LoteDisponivel::disponivel)
            .sum();
    try {
      List<Alocacao> alocacoes = RegraFefo.alocar(lotes, q, HOJE);
      assertThat(alocacoes.stream().mapToLong(Alocacao::quantidade).sum()).isEqualTo(q);
      for (Alocacao a : alocacoes) {
        LoteDisponivel lote = porSaldo.get(a.saldoId());
        assertThat(a.quantidade()).isPositive().isLessThanOrEqualTo(lote.disponivel());
        assertThat(RegraFefo.vencido(lote.validade(), HOJE)).isFalse();
      }
    } catch (RegraDeNegocioException e) {
      assertThat(e.violacao()).isEqualTo(Violacao.SALDO_INSUFICIENTE);
      assertThat(elegivel).isLessThan(q);
    }
  }

  @Property
  void soDeixaLoteParcialNoUltimoEEmOrdemDeValidade(
      @ForAll("lotes") List<LoteDisponivel> lotes, @ForAll @LongRange(min = 1, max = 2000) long q) {
    List<Alocacao> alocacoes;
    try {
      alocacoes = RegraFefo.alocar(lotes, q, HOJE);
    } catch (RegraDeNegocioException e) {
      return;
    }
    Map<UUID, LoteDisponivel> porSaldo =
        lotes.stream().collect(Collectors.toMap(LoteDisponivel::saldoId, Function.identity()));
    List<LocalDate> validades = new ArrayList<>();
    for (int i = 0; i < alocacoes.size(); i++) {
      LoteDisponivel lote = porSaldo.get(alocacoes.get(i).saldoId());
      validades.add(lote.validade() == null ? LocalDate.MAX : lote.validade());
      if (i < alocacoes.size() - 1) {
        assertThat(alocacoes.get(i).quantidade()).isEqualTo(lote.disponivel());
      }
    }
    assertThat(validades).isSorted();
  }
}
