package io.github.rafaelholder.estoque.integracao;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.rafaelholder.estoque.dominio.Papel;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** OWASP API4: cada usuário tem o seu balde; estourar o limite dá 429 com Retry-After. */
@TestPropertySource(properties = "estoque.seguranca.requisicoes-por-minuto=5")
class LimiteDeRequisicoesTest extends TesteDeIntegracao {

  @Test
  void api4_sextaRequisicaoNoMesmoMinutoRecebe429() throws Exception {
    Ator apressado = ator(Papel.OPERADOR);
    for (int i = 0; i < 5; i++) {
      consultar(apressado, "/api/v1/depositos").andExpect(status().isOk());
    }
    consultar(apressado, "/api/v1/depositos")
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists("Retry-After"))
        .andExpect(jsonPath("$.codigo").value("limite-de-requisicoes"));

    // O balde é por usuário: outra pessoa não é afetada.
    consultar(ator(Papel.OPERADOR), "/api/v1/depositos").andExpect(status().isOk());
  }
}
