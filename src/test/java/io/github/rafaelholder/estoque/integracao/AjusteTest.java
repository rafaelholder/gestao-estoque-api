package io.github.rafaelholder.estoque.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.rafaelholder.estoque.dominio.Papel;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AjusteTest extends TesteDeIntegracao {

  final Ator operador = ator(Papel.OPERADOR);
  final Ator gestor = ator(Papel.GESTOR);
  final Ator outroGestor = ator(Papel.GESTOR);
  UUID deposito;
  UUID produto;
  UUID lote;

  @BeforeEach
  void estoqueInicial() throws Exception {
    deposito = novoDeposito(operador, gestor, outroGestor);
    produto = novoProduto();
    lote = entrada(operador, deposito, produto, "L1", null, 100);
  }

  String url() {
    return "/api/v1/depositos/" + deposito + "/ajustes";
  }

  @Test
  void rn05_ajustePequenoEhAplicadoNaHora() throws Exception {
    enviar(
            gestor,
            url(),
            corpo(
                "produtoId",
                produto,
                "loteId",
                lote,
                "delta",
                -5,
                "motivo",
                "Quebra na conferência"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.status").value("APLICADO"))
        .andExpect(jsonPath("$.operacaoId").exists());
    assertThat(disponivel(deposito, produto)).isEqualTo(95);
  }

  @Test
  void rn05_ajusteGrandeEsperaOutroGestor() throws Exception {
    String ajusteId =
        corpoDe(
                enviar(
                        gestor,
                        url(),
                        corpo(
                            "produtoId",
                            produto,
                            "loteId",
                            lote,
                            "delta",
                            30,
                            "motivo",
                            "Inventário anual encontrou sobra"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("PENDENTE")))
            .path("id")
            .asString();
    assertThat(disponivel(deposito, produto)).isEqualTo(100);

    String decisao = "/api/v1/ajustes/" + ajusteId + "/decisao";
    enviar(gestor, decisao, corpo("aprovar", true))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.codigo").value("aprovador-igual-solicitante"))
        .andExpect(jsonPath("$.regra").value("RN-05"));

    enviar(outroGestor, decisao, corpo("aprovar", true))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("APLICADO"));
    assertThat(disponivel(deposito, produto)).isEqualTo(130);

    enviar(outroGestor, decisao, corpo("aprovar", true))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.codigo").value("ajuste-nao-pendente"));
  }

  @Test
  void rn05_ajusteRejeitadoNaoMexeNoSaldo() throws Exception {
    String ajusteId =
        corpoDe(
                enviar(
                    gestor,
                    url(),
                    corpo(
                        "produtoId",
                        produto,
                        "loteId",
                        lote,
                        "delta",
                        -50,
                        "motivo",
                        "Suspeita de furto no turno")))
            .path("id")
            .asString();
    enviar(outroGestor, "/api/v1/ajustes/" + ajusteId + "/decisao", corpo("aprovar", false))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("REJEITADO"));
    assertThat(disponivel(deposito, produto)).isEqualTo(100);
  }

  @Test
  void rn01_ajusteNegativoMaiorQueODisponivelEhRecusado() throws Exception {
    enviar(
            gestor,
            url(),
            corpo(
                "produtoId",
                produto,
                "loteId",
                lote,
                "delta",
                -101,
                "motivo",
                "Baixa por avaria total"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.regra").value("RN-01"));
  }

  @Test
  void rn05_ajusteExigeMotivoDescritivoEDeltaDiferenteDeZero() throws Exception {
    enviar(
            gestor,
            url(),
            corpo("produtoId", produto, "loteId", lote, "delta", 1, "motivo", "curto"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.erros[0].campo").value("motivo"));
    enviar(
            gestor,
            url(),
            corpo(
                "produtoId", produto, "loteId", lote, "delta", 0, "motivo", "Motivo bem descrito"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void rn05_loteDeOutroProdutoEhRecusado() throws Exception {
    UUID outroProduto = novoProduto();
    enviar(
            gestor,
            url(),
            corpo(
                "produtoId",
                outroProduto,
                "loteId",
                lote,
                "delta",
                1,
                "motivo",
                "Lote trocado na etiqueta"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.codigo").value("lote-de-outro-produto"));
  }

  @Test
  void rn05_operadorNaoAjusta() throws Exception {
    enviar(
            operador,
            url(),
            corpo(
                "produtoId",
                produto,
                "loteId",
                lote,
                "delta",
                1,
                "motivo",
                "Tentativa do operador"))
        .andExpect(status().isForbidden());
  }
}
