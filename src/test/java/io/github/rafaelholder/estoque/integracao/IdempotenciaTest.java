package io.github.rafaelholder.estoque.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.rafaelholder.estoque.dominio.Papel;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class IdempotenciaTest extends TesteDeIntegracao {

  final Ator operador = ator(Papel.OPERADOR);

  long movimentacoesNoDeposito(UUID deposito) {
    return DONO.sql("SELECT count(*) FROM movimentacao WHERE deposito_id = :d")
        .param("d", deposito)
        .query(Long.class)
        .single();
  }

  @Test
  void rn08_mesmaChaveEMesmoCorpoDevolvemAMesmaRespostaSemDuplicar() throws Exception {
    UUID deposito = novoDeposito(operador);
    UUID produto = novoProduto();
    String chave = novaChave();
    var corpo = corpo("produtoId", produto, "lote", "L1", "quantidade", 10);
    String url = "/api/v1/depositos/" + deposito + "/entradas";
    String primeira =
        enviar(operador, url, chave, corpo)
            .andExpect(status().isCreated())
            .andExpect(header().doesNotExist("Idempotent-Replayed"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String segunda =
        enviar(operador, url, chave, corpo)
            .andExpect(status().isCreated())
            .andExpect(header().string("Idempotent-Replayed", "true"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(json.readTree(segunda)).isEqualTo(json.readTree(primeira));
    assertThat(movimentacoesNoDeposito(deposito)).isEqualTo(1);
    assertThat(disponivel(deposito, produto)).isEqualTo(10);
  }

  @Test
  void rn08_mesmaChaveComOutroCorpoEhRecusada() throws Exception {
    UUID deposito = novoDeposito(operador);
    UUID produto = novoProduto();
    String chave = novaChave();
    String url = "/api/v1/depositos/" + deposito + "/entradas";
    enviar(operador, url, chave, corpo("produtoId", produto, "lote", "L1", "quantidade", 10));
    enviar(operador, url, chave, corpo("produtoId", produto, "lote", "L1", "quantidade", 11))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.regra").value("RN-08"));
    assertThat(disponivel(deposito, produto)).isEqualTo(10);
  }

  @Test
  void rn08_semChaveOuComChaveMalFormadaEhRecusado() throws Exception {
    UUID deposito = novoDeposito(operador);
    String url = "/api/v1/depositos/" + deposito + "/entradas";
    var corpo = corpo("produtoId", novoProduto(), "lote", "L1", "quantidade", 1);
    enviar(operador, url, null, corpo)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.codigo").value("idempotency-key-obrigatoria"));
    enviar(operador, url, "curta", corpo).andExpect(status().isBadRequest());
    enviar(operador, url, "tem espaço e acento", corpo).andExpect(status().isBadRequest());
  }

  @Test
  void rn08_comandoQueFalhouNaoGastaAChave() throws Exception {
    UUID deposito = novoDeposito(operador);
    UUID produto = novoProduto();
    String chave = novaChave();
    String saida = "/api/v1/depositos/" + deposito + "/saidas";
    var corpo = corpo("produtoId", produto, "quantidade", 5);
    enviar(operador, saida, chave, corpo).andExpect(status().isUnprocessableContent());
    entrada(operador, deposito, produto, "L1", null, 5);
    enviar(operador, saida, chave, corpo)
        .andExpect(status().isCreated())
        .andExpect(header().doesNotExist("Idempotent-Replayed"));
    assertThat(disponivel(deposito, produto)).isZero();
  }

  @Test
  void rn08_aChaveValePorUsuario() throws Exception {
    Ator outro = ator(Papel.OPERADOR);
    UUID deposito = novoDeposito(operador, outro);
    UUID produto = novoProduto();
    String chave = novaChave();
    String url = "/api/v1/depositos/" + deposito + "/entradas";
    var corpo = corpo("produtoId", produto, "lote", "L1", "quantidade", 3);
    enviar(operador, url, chave, corpo).andExpect(status().isCreated());
    enviar(outro, url, chave, corpo)
        .andExpect(status().isCreated())
        .andExpect(header().doesNotExist("Idempotent-Replayed"));
    assertThat(disponivel(deposito, produto)).isEqualTo(6);
  }
}
