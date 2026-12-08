package io.github.rafaelholder.estoque.aplicacao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PaginaTest {

  @Test
  void pedeUmAMaisParaSaberSeHaProximaPagina() {
    assertThat(Pagina.maisUm(1)).isEqualTo(2);
    assertThat(Pagina.maisUm(Pagina.LIMITE_MAXIMO)).isEqualTo(Pagina.LIMITE_MAXIMO + 1);
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -1, 201, Integer.MAX_VALUE, Integer.MIN_VALUE})
  void limiteForaDaFaixaEhRecusadoSemEstourar(int limite) {
    assertThatThrownBy(() -> Pagina.maisUm(limite))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("entre 1 e 200");
  }

  @Test
  void ultimaPaginaNaoTemCursor() {
    assertThat(Pagina.de(List.of("a", "b"), 2, s -> s).proximoCursor()).isNull();
    assertThat(Pagina.de(List.of("a", "b", "c"), 2, s -> s).proximoCursor()).isEqualTo("b");
  }
}
