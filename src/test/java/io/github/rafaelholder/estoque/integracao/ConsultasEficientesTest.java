package io.github.rafaelholder.estoque.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.rafaelholder.estoque.dominio.Papel;
import java.util.UUID;
import net.ttddyy.dsproxy.QueryCountHolder;
import org.junit.jupiter.api.Test;

/**
 * As listagens custam um número fixo de queries, qualquer que seja o tamanho da página (sem N+1).
 * Cada listagem = 1 query de autorização (vínculo com o depósito) + 1 query com JOIN.
 */
class ConsultasEficientesTest extends TesteDeIntegracao {

  final Ator operador = ator(Papel.OPERADOR);

  long selectsDe(String url) throws Exception {
    QueryCountHolder.clear();
    consultar(operador, url).andExpect(status().isOk());
    long selects = QueryCountHolder.getGrandTotal().getSelect();
    QueryCountHolder.clear();
    return selects;
  }

  @Test
  void listagensNaoTemNMaisUm() throws Exception {
    UUID deposito = novoDeposito(operador);
    for (int i = 0; i < 15; i++) {
      UUID produto = novoProduto();
      entrada(operador, deposito, produto, "L" + i, null, 1 + i);
    }
    assertThat(selectsDe("/api/v1/depositos/" + deposito + "/saldos")).isEqualTo(2);
    assertThat(selectsDe("/api/v1/depositos/" + deposito + "/movimentacoes?limite=50"))
        .isEqualTo(2);
    assertThat(selectsDe("/api/v1/produtos?limite=50")).isEqualTo(1);
    assertThat(selectsDe("/api/v1/depositos")).isEqualTo(1);
  }
}
