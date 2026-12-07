package io.github.rafaelholder.estoque.dominio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PoliticasTest {

  @ParameterizedTest(name = "saldo {0}, delta {1}: exige aprovação = {2}")
  @CsvSource({
    "100, 5, false",
    "100, -5, false",
    "100, 6, true",
    "100, -6, true",
    "1000, 50, false",
    "0, 1, true",
    "3, 1, true"
  })
  void rn05_ajusteAcimaDoLimiteExigeAprovacao(long saldo, long delta, boolean exige) {
    assertThat(PoliticaAjuste.exigeAprovacao(saldo, delta, 5)).isEqualTo(exige);
  }

  @Test
  void rn05_deltaZeroEhInvalido() {
    assertThatThrownBy(() -> PoliticaAjuste.exigeAprovacao(10, 0, 5))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rn05_solicitanteNaoAprovaOProprioAjuste() {
    Usuario gestor = new Usuario("g1", Set.of(Papel.GESTOR));
    assertThatThrownBy(() -> PoliticaAjuste.validarAprovador("g1", gestor))
        .isInstanceOfSatisfying(
            RegraDeNegocioException.class,
            e -> assertThat(e.violacao()).isEqualTo(Violacao.APROVADOR_IGUAL_SOLICITANTE));
    PoliticaAjuste.validarAprovador("g2", gestor);
  }

  @ParameterizedTest(name = "antes {0}, depois {1}, ponto {2}: alerta = {3}")
  @CsvSource({
    "20, 19, 20, true",
    "25, 10, 20, true",
    "19, 10, 20, false",
    "30, 20, 20, false",
    "10, 0, 0, false"
  })
  void rn07_alertaSoNoCruzamentoDoPontoDeReposicao(
      long antes, long depois, long ponto, boolean alerta) {
    assertThat(PoliticaReposicao.deveAlertar(antes, depois, ponto)).isEqualTo(alerta);
  }

  @Test
  void usuarioCopiaPapeis() {
    Usuario u = new Usuario("x", Set.of(Papel.AUDITOR));
    assertThat(u.tem(Papel.AUDITOR)).isTrue();
    assertThat(u.tem(Papel.GESTOR)).isFalse();
  }

  @Test
  void violacoesApontamParaUmaRegra() {
    for (Violacao v : Violacao.values()) {
      assertThat(v.regra()).matches("(RN|CAD)-\\d{2}");
      assertThat(v.codigo()).matches("[a-z-]+");
      assertThat(new RegraDeNegocioException(v).getMessage()).isEqualTo(v.titulo());
    }
  }
}
