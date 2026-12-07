package io.github.rafaelholder.estoque.dominio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.rafaelholder.estoque.dominio.RegraFefo.Alocacao;
import io.github.rafaelholder.estoque.dominio.RegraFefo.LoteDisponivel;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RegraFefoTest {

  static final LocalDate HOJE = LocalDate.of(2026, 12, 6);

  static LoteDisponivel lote(String nome, LocalDate validade, long disponivel) {
    return new LoteDisponivel(
        UUID.nameUUIDFromBytes(("s" + nome).getBytes()),
        UUID.nameUUIDFromBytes(nome.getBytes()),
        validade,
        disponivel);
  }

  @Test
  void rn02_consomePrimeiroOLoteQueVencePrimeiro() {
    LoteDisponivel tardio = lote("B", HOJE.plusDays(30), 10);
    LoteDisponivel cedo = lote("A", HOJE.plusDays(5), 4);
    List<Alocacao> alocacoes = RegraFefo.alocar(List.of(tardio, cedo), 6, HOJE);
    assertThat(alocacoes)
        .containsExactly(
            new Alocacao(cedo.saldoId(), cedo.loteId(), 4),
            new Alocacao(tardio.saldoId(), tardio.loteId(), 2));
  }

  @Test
  void rn02_loteSemValidadeVaiPorUltimo() {
    LoteDisponivel semValidade = lote("S", null, 10);
    LoteDisponivel comValidade = lote("C", HOJE.plusYears(2), 10);
    List<Alocacao> alocacoes = RegraFefo.alocar(List.of(semValidade, comValidade), 5, HOJE);
    assertThat(alocacoes).extracting(Alocacao::loteId).containsExactly(comValidade.loteId());
  }

  @Test
  void rn09_loteVencidoNaoSaiMasNoDiaDaValidadeAindaSai() {
    LoteDisponivel vencido = lote("V", HOJE.minusDays(1), 100);
    LoteDisponivel venceHoje = lote("H", HOJE, 3);
    List<Alocacao> alocacoes = RegraFefo.alocar(List.of(vencido, venceHoje), 3, HOJE);
    assertThat(alocacoes).extracting(Alocacao::loteId).containsExactly(venceHoje.loteId());
  }

  @Test
  void rn01_eRn09_saldoInsuficienteExplicaQuantoEstaBloqueadoPorValidade() {
    LoteDisponivel vencido = lote("V", HOJE.minusDays(1), 100);
    LoteDisponivel bom = lote("B", HOJE.plusDays(1), 12);
    assertThatThrownBy(() -> RegraFefo.alocar(List.of(vencido, bom), 30, HOJE))
        .isInstanceOfSatisfying(
            RegraDeNegocioException.class,
            e -> assertThat(e.violacao()).isEqualTo(Violacao.SALDO_INSUFICIENTE))
        .hasMessage(
            "Saldo disponível 12; solicitado 30 (100 em lotes vencidos, bloqueados pela RN-09)");
  }

  @Test
  void rn01_semSaldoNenhumNaoAlocaNada() {
    assertThatThrownBy(() -> RegraFefo.alocar(List.of(), 1, HOJE))
        .isInstanceOf(RegraDeNegocioException.class)
        .hasMessage("Saldo disponível 0; solicitado 1");
  }

  @Test
  void quantidadeDeveSerPositiva() {
    assertThatThrownBy(() -> RegraFefo.alocar(List.of(lote("A", null, 1)), 0, HOJE))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void ignoraLotesZerados() {
    LoteDisponivel zerado = lote("Z", HOJE, 0);
    LoteDisponivel cheio = lote("C", HOJE.plusDays(9), 5);
    assertThat(RegraFefo.alocar(List.of(zerado, cheio), 5, HOJE))
        .extracting(Alocacao::loteId)
        .containsExactly(cheio.loteId());
  }
}
